package com.flagzen.acceptance.steps;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.acceptance.fixtures.CheckoutFlow;
import com.flagzen.acceptance.fixtures.DarkMode;
import com.flagzen.acceptance.fixtures.PaymentRetry;
import com.flagzen.hooks.DeadFlagReport;
import com.flagzen.hooks.HotspotRanking;
import com.flagzen.hooks.UsageSnapshot;
import com.flagzen.hooks.UsageStatisticsCollector;
import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.FeatureMetadata;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Step definitions for the flagzen-hooks usage-statistics domain
 * (slice-04 US-3, slice-05 US-4, slice-06 US-5).
 *
 * <p>Drives the production surface end-to-end: a {@link UsageStatisticsCollector}
 * registered as an ordinary hook through {@code FlagZen.dispatcher(...)}, dispatch
 * traffic through resolved feature proxies, reads through
 * {@link UsageStatisticsCollector#snapshot()}, dead-flag reports through
 * {@link DeadFlagReport#from} against the compiled {@code ServiceLoader} inventory,
 * and hotspot rankings through {@link HotspotRanking#from}.
 */
public class UsageStatisticsSteps {

    private InMemoryFlagProvider flagProvider;
    private FeatureDispatcher dispatcher;
    private UsageStatisticsCollector collector;
    private UsageSnapshot snapshot;
    private Throwable queryFailure;
    private Instant beforeCollectorCreated;
    private Instant beforeTraffic;
    private String dispatchedFeatureKey;
    private Map<String, Long> expectedVariantCounts;
    private DeadFlagReport deadFlagReport;
    private Instant fixedWindowStart;
    private String seasonalFeatureKey;
    private HotspotRanking hotspotRanking;
    private HotspotRanking.Entry inspectedHotspotEntry;
    private List<String> expectedRankingOrder;
    private Map<String, Long> expectedRankingCounts;

    // --- Scenario: Developer reads per-variant usage on demand ---

    @Given("Marco's service dispatched {string} {int} times to {word} and {int} times to {word}")
    @Given("{string} dispatched {int} times to {word} and {int} times to {word}")
    public void marcosServiceDispatchedTimesToVariants(
            String featureKey, int firstCount, String firstVariant, int secondCount, String secondVariant) {
        registerStatisticsCollector();
        beforeTraffic = Instant.now();
        dispatchedFeatureKey = featureKey;
        expectedVariantCounts = Map.of(firstVariant, (long) firstCount, secondVariant, (long) secondCount);
        // The generated proxy re-resolves per call (ADR-004), so flipping the provider
        // value between call batches serves both variants through one proxy instance.
        CheckoutFlow checkoutFlow = dispatcher.resolve(CheckoutFlow.class);
        dispatchBatch(featureKey, firstVariant, firstCount, checkoutFlow::execute);
        dispatchBatch(featureKey, secondVariant, secondCount, checkoutFlow::execute);
    }

    @When("he queries the usage snapshot")
    @When("Marco queries the usage snapshot")
    @When("the usage snapshot is queried after all threads complete")
    public void theUsageSnapshotIsQueried() {
        queryFailure = catchThrowable(() -> snapshot = collector.snapshot());
    }

    @Then("he sees both per-variant counts and the last-dispatched timestamp for {string}")
    public void heSeesPerVariantCountsAndLastDispatchedTimestampFor(String featureKey) {
        UsageSnapshot.FeatureUsage usage = snapshot.features().get(featureKey);
        assertThat(usage).as("usage entry for %s", featureKey).isNotNull();
        assertThat(usage.variantCounts()).containsExactlyInAnyOrderEntriesOf(expectedVariantCounts);
        assertThat(usage.lastDispatched()).isBetween(beforeTraffic, Instant.now());
    }

    @And("the snapshot states when the observation window began")
    public void theSnapshotStatesWhenTheObservationWindowBegan() {
        assertThat(snapshot.windowStart()).isBetween(beforeCollectorCreated, Instant.now());
        if (dispatchedFeatureKey != null) {
            assertThat(snapshot.windowStart())
                    .isBeforeOrEqualTo(snapshot.features().get(dispatchedFeatureKey).lastDispatched());
        }
    }

    // --- Scenario: Empty snapshot before traffic is a valid answer ---

    @Given("the statistics collector is registered and no dispatch has occurred")
    public void theStatisticsCollectorIsRegisteredAndNoDispatchHasOccurred() {
        registerStatisticsCollector();
    }

    @Then("he receives an empty snapshot with the window start")
    public void heReceivesAnEmptySnapshotWithTheWindowStart() {
        assertThat(snapshot).isNotNull();
        assertThat(snapshot.features()).isEmpty();
        assertThat(snapshot.windowStart()).isBetween(beforeCollectorCreated, Instant.now());
    }

    @And("no error is raised")
    public void noErrorIsRaised() {
        assertThat(queryFailure).isNull();
    }

    // --- Scenario: Counts are exact under concurrent dispatch (@property) ---

    @Given("{int} threads each dispatch {string} {int} times concurrently")
    public void threadsEachDispatchTimesConcurrently(int threadCount, String featureKey, int dispatchesPerThread)
            throws InterruptedException {
        registerStatisticsCollector();
        flagProvider.set(featureKey, "STANDARD");
        PaymentRetry paymentRetry = dispatcher.resolve(PaymentRetry.class);
        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        try {
            List<Future<?>> workers = new ArrayList<>();
            for (int thread = 0; thread < threadCount; thread++) {
                workers.add(executor.submit(() -> {
                    startGate.await();
                    for (int i = 0; i < dispatchesPerThread; i++) {
                        paymentRetry.execute();
                    }
                    return null;
                }));
            }
            startGate.countDown();
            for (Future<?> worker : workers) {
                awaitWorker(worker);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Then("the total count for {string} is exactly {int}")
    public void theTotalCountForIsExactly(String featureKey, int expectedTotal) {
        assertThat(snapshot.features().get(featureKey).totalCount()).isEqualTo(expectedTotal);
    }

    // --- slice-05: dead-flag report (US-4) ---

    @Given("{string} is a compiled feature in Marco's service")
    public void isACompiledFeatureInMarcosService(String featureKey) {
        assertThat(compiledInventory())
                .as("compiled ServiceLoader inventory must contain %s", featureKey)
                .extracting(FeatureMetadata::flagKey)
                .contains(featureKey);
    }

    @And("it has zero observed dispatches since the observation window began")
    public void itHasZeroObservedDispatchesSinceTheObservationWindowBegan() {
        registerStatisticsCollector();
    }

    @Given("{string} was dispatched during the observation window")
    public void wasDispatchedDuringTheObservationWindow(String featureKey) {
        registerStatisticsCollector();
        dispatchFeature(featureKey, 1);
    }

    @Given("{string} has zero dispatches in a 32-day July window")
    public void hasZeroDispatchesInA32DayJulyWindow(String featureKey) {
        // 32-day window: observation began 2026-07-01, judged on 2026-08-02.
        seasonalFeatureKey = featureKey;
        fixedWindowStart = Instant.parse("2026-07-01T00:00:00Z");
        collector = new UsageStatisticsCollector(InstantSource.fixed(fixedWindowStart));
    }

    @When("Marco requests the dead-flag report")
    @When("Marco reads the dead-flag report")
    public void marcoRequestsTheDeadFlagReport() {
        queryFailure = catchThrowable(
                () -> deadFlagReport = DeadFlagReport.from(collector.snapshot(), compiledInventory()));
    }

    @Then("{string} is listed as a removal candidate")
    public void isListedAsARemovalCandidate(String featureKey) {
        assertThat(deadFlagReport.removalCandidates()).contains(featureKey);
    }

    @And("the report states the observation window start")
    public void theReportStatesTheObservationWindowStart() {
        assertThat(deadFlagReport.windowStart()).isBetween(beforeCollectorCreated, Instant.now());
    }

    @Then("{string} is not listed")
    public void isNotListed(String featureKey) {
        assertThat(deadFlagReport.removalCandidates()).doesNotContain(featureKey);
    }

    @Then("the entry shows the exact window so he can defer deletion of a seasonal flag")
    public void theEntryShowsTheExactWindowForDeferralJudgment() {
        assertThat(deadFlagReport.removalCandidates()).contains(seasonalFeatureKey);
        assertThat(deadFlagReport.windowStart()).isEqualTo(fixedWindowStart);
    }

    // --- slice-06: hotspot ranking (US-5) ---

    @Given("{string} has {int}, {string} {int}, and {string} {int} dispatches")
    public void featuresHaveDispatchVolumes(
            String firstKey, int firstCount, String secondKey, int secondCount, String thirdKey, int thirdCount) {
        registerStatisticsCollector();
        expectedRankingOrder = List.of(firstKey, secondKey, thirdKey);
        expectedRankingCounts = Map.of(
                firstKey, (long) firstCount, secondKey, (long) secondCount, thirdKey, (long) thirdCount);
        dispatchFeature(firstKey, firstCount);
        dispatchFeature(secondKey, secondCount);
        dispatchFeature(thirdKey, thirdCount);
    }

    @When("Marco requests the hotspot ranking")
    public void marcoRequestsTheHotspotRanking() {
        queryFailure = catchThrowable(() -> hotspotRanking = HotspotRanking.from(collector.snapshot()));
    }

    @Then("the features appear in that order with their dispatch counts")
    public void theFeaturesAppearInThatOrderWithTheirDispatchCounts() {
        assertThat(hotspotRanking.entries())
                .extracting(HotspotRanking.Entry::featureKey)
                .containsExactlyElementsOf(expectedRankingOrder);
        for (HotspotRanking.Entry entry : hotspotRanking.entries()) {
            assertThat(entry.totalCount())
                    .as("dispatch count shown for %s", entry.featureKey())
                    .isEqualTo(expectedRankingCounts.get(entry.featureKey()));
        }
    }

    @When("Marco inspects the {string} hotspot entry")
    public void marcoInspectsTheHotspotEntry(String featureKey) {
        hotspotRanking = HotspotRanking.from(collector.snapshot());
        inspectedHotspotEntry = hotspotRanking.entries().stream()
                .filter(entry -> entry.featureKey().equals(featureKey))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no hotspot entry for " + featureKey));
    }

    @Then("he sees the per-variant distribution")
    public void heSeesThePerVariantDistribution() {
        assertThat(inspectedHotspotEntry.variantCounts())
                .containsExactlyInAnyOrderEntriesOf(expectedVariantCounts);
    }

    @Given("a usage snapshot has been collected")
    public void aUsageSnapshotHasBeenCollected() {
        registerStatisticsCollector();
        CheckoutFlow checkoutFlow = dispatcher.resolve(CheckoutFlow.class);
        dispatchBatch("checkout-flow", "STREAMLINED", 9, checkoutFlow::execute);
        dispatchBatch("checkout-flow", "CLASSIC", 3, checkoutFlow::execute);
        dispatchFeature("payment-retry", 7);
        dispatchFeature("dark-mode", 2);
        snapshot = collector.snapshot();
    }

    @When("Marco compares the hotspot ranking against the snapshot")
    public void marcoComparesTheHotspotRankingAgainstTheSnapshot() {
        hotspotRanking = HotspotRanking.from(snapshot);
    }

    @Then("every count in the ranking equals the corresponding snapshot count")
    public void everyCountInTheRankingEqualsTheCorrespondingSnapshotCount() {
        assertThat(hotspotRanking.entries())
                .extracting(HotspotRanking.Entry::featureKey)
                .containsExactlyInAnyOrderElementsOf(snapshot.features().keySet());
        for (HotspotRanking.Entry entry : hotspotRanking.entries()) {
            UsageSnapshot.FeatureUsage usage = snapshot.features().get(entry.featureKey());
            assertThat(entry.totalCount())
                    .as("total count for %s", entry.featureKey())
                    .isEqualTo(usage.totalCount());
            assertThat(entry.variantCounts())
                    .as("variant counts for %s", entry.featureKey())
                    .containsExactlyInAnyOrderEntriesOf(usage.variantCounts());
        }
    }

    // --- Feature-end audit pins (2026-07-17): outcome buckets at the acceptance surface ---

    @Given("Marco's service resolved {string} {int} times to {word}")
    public void marcosServiceResolvedTimesTo(String featureKey, int resolvedCount, String variantValue) {
        registerStatisticsCollector();
        dispatchBatch(featureKey, variantValue, resolvedCount, proxyDispatch(featureKey));
    }

    @And("{int} more {string} dispatches served the unmatched value {string} and fell back")
    public void moreDispatchesServedTheUnmatchedValueAndFellBack(
            int fallbackCount, String featureKey, String unmatchedValue) {
        dispatchBatch(featureKey, unmatchedValue, fallbackCount, proxyDispatch(featureKey));
    }

    @Then("the {string} entry shows {int} resolved and {int} noop-fallback dispatches")
    public void theEntryShowsResolvedAndNoopFallbackDispatches(String featureKey, int resolved, int noopFallback) {
        UsageSnapshot.FeatureUsage usage = snapshot.features().get(featureKey);
        assertThat(usage).as("usage entry for %s", featureKey).isNotNull();
        assertThat(usage.outcomeCounts()).containsExactlyInAnyOrderEntriesOf(Map.of(
                DispatchOutcome.RESOLVED, (long) resolved,
                DispatchOutcome.NOOP_FALLBACK, (long) noopFallback));
    }

    @Given("the window's only {string} traffic is {int} dispatches that all fell back with a no-op")
    public void theWindowsOnlyTrafficIsDispatchesThatAllFellBackWithANoOp(String featureKey, int fallbackCount) {
        registerStatisticsCollector();
        dispatchBatch(featureKey, UNMATCHED_PROVIDER_VALUE, fallbackCount, proxyDispatch(featureKey));
    }

    @Then("every compiled feature is listed as a removal candidate")
    public void everyCompiledFeatureIsListedAsARemovalCandidate() {
        List<String> compiledKeys = compiledInventory().stream()
                .map(FeatureMetadata::flagKey)
                .distinct()
                .sorted()
                .toList();
        assertThat(deadFlagReport.removalCandidates()).containsExactlyElementsOf(compiledKeys);
    }

    @Given("{string} resolved {int} dispatches to {word} and fell back on {int} more")
    public void resolvedDispatchesToAndFellBackOnMore(
            String featureKey, int resolvedCount, String variantValue, int fallbackCount) {
        registerStatisticsCollector();
        dispatchBatch(featureKey, variantValue, resolvedCount, proxyDispatch(featureKey));
        dispatchBatch(featureKey, UNMATCHED_PROVIDER_VALUE, fallbackCount, proxyDispatch(featureKey));
    }

    @And("{string} has {int} cleanly resolved dispatches")
    public void hasCleanlyResolvedDispatches(String featureKey, int resolvedCount) {
        dispatchFeature(featureKey, resolvedCount);
    }

    @Then("{string} outranks {string} with a volume of {int}")
    public void outranksWithAVolumeOf(String hotterKey, String colderKey, int volume) {
        List<String> rankedKeys = hotspotRanking.entries().stream()
                .map(HotspotRanking.Entry::featureKey)
                .toList();
        assertThat(rankedKeys).containsSubsequence(hotterKey, colderKey);
        HotspotRanking.Entry hotterEntry = hotspotRanking.entries().get(rankedKeys.indexOf(hotterKey));
        assertThat(hotterEntry.totalCount()).as("volume of %s", hotterKey).isEqualTo(volume);
    }

    @Then("the ranking has no entries")
    public void theRankingHasNoEntries() {
        assertThat(hotspotRanking.entries()).isEmpty();
    }

    /** A provider value matching no declared variant: under NOOP fallback it yields a NOOP_FALLBACK outcome. */
    private static final String UNMATCHED_PROVIDER_VALUE = "unmatched-provider-value";

    /** Dispatches a feature through its resolved fixture proxy, one hook-visible event per call. */
    private void dispatchFeature(String featureKey, int times) {
        String cleanlyResolvingVariant = switch (featureKey) {
            case "checkout-flow" -> "STREAMLINED";
            case "payment-retry" -> "STANDARD";
            case "dark-mode" -> "ENABLED";
            default -> throw new IllegalArgumentException("no dispatch fixture wired for feature key: " + featureKey);
        };
        dispatchBatch(featureKey, cleanlyResolvingVariant, times, proxyDispatch(featureKey));
    }

    /** One proxy-backed dispatch call for the fixture behind {@code featureKey}. */
    private Runnable proxyDispatch(String featureKey) {
        return switch (featureKey) {
            case "checkout-flow" -> dispatcher.resolve(CheckoutFlow.class)::execute;
            case "payment-retry" -> dispatcher.resolve(PaymentRetry.class)::execute;
            case "dark-mode" -> dispatcher.resolve(DarkMode.class)::apply;
            default -> throw new IllegalArgumentException("no dispatch fixture wired for feature key: " + featureKey);
        };
    }

    /** The compiled "what exists" side: the real generated-registry seam, reused not rebuilt. */
    private static List<FeatureMetadata<?>> compiledInventory() {
        List<FeatureMetadata<?>> inventory = new ArrayList<>();
        ServiceLoader.load(FeatureMetadata.class).forEach(inventory::add);
        return inventory;
    }

    /** One collector-backed dispatcher per scenario, with creation time bounded for window-start assertions. */
    private void registerStatisticsCollector() {
        flagProvider = new InMemoryFlagProvider();
        beforeCollectorCreated = Instant.now();
        collector = new UsageStatisticsCollector();
        dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider).hook(collector));
    }

    /** Serves {@code variantValue} for {@code featureKey}, then fires {@code times} dispatches through the proxy call. */
    private void dispatchBatch(String featureKey, String variantValue, int times, Runnable proxyDispatch) {
        flagProvider.set(featureKey, variantValue);
        for (int i = 0; i < times; i++) {
            proxyDispatch.run();
        }
    }

    private static void awaitWorker(Future<?> worker) throws InterruptedException {
        try {
            worker.get(60, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (ExecutionException | TimeoutException failure) {
            throw new AssertionError("concurrent dispatch worker failed", failure);
        }
    }
}
