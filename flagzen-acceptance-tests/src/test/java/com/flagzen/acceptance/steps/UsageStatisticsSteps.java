package com.flagzen.acceptance.steps;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.acceptance.fixtures.CheckoutFlow;
import com.flagzen.acceptance.fixtures.PaymentRetry;
import com.flagzen.hooks.DeadFlagReport;
import com.flagzen.hooks.UsageSnapshot;
import com.flagzen.hooks.UsageStatisticsCollector;
import com.flagzen.internal.InMemoryFlagProvider;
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
 * (slice-04 US-3, slice-05 US-4).
 *
 * <p>Drives the production surface end-to-end: a {@link UsageStatisticsCollector}
 * registered as an ordinary hook through {@code FlagZen.dispatcher(...)}, dispatch
 * traffic through resolved feature proxies, reads through
 * {@link UsageStatisticsCollector#snapshot()}, and dead-flag reports through
 * {@link DeadFlagReport#from} against the compiled {@code ServiceLoader} inventory.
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

    // --- Scenario: Developer reads per-variant usage on demand ---

    @Given("Marco's service dispatched {string} {int} times to {word} and {int} times to {word}")
    public void marcosServiceDispatchedTimesToVariants(
            String featureKey, int firstCount, String firstVariant, int secondCount, String secondVariant) {
        registerStatisticsCollector();
        beforeTraffic = Instant.now();
        dispatchedFeatureKey = featureKey;
        expectedVariantCounts = Map.of(firstVariant, (long) firstCount, secondVariant, (long) secondCount);
        // The generated proxy re-resolves per call (ADR-004), so flipping the provider
        // value between call batches serves both variants through one proxy instance.
        CheckoutFlow checkoutFlow = dispatcher.resolve(CheckoutFlow.class);
        dispatchBatch(checkoutFlow, featureKey, firstVariant, firstCount);
        dispatchBatch(checkoutFlow, featureKey, secondVariant, secondCount);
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
        CheckoutFlow checkoutFlow = dispatcher.resolve(CheckoutFlow.class);
        dispatchBatch(checkoutFlow, featureKey, "STREAMLINED", 1);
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
        deadFlagReport = DeadFlagReport.from(collector.snapshot(), compiledInventory());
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

    private void dispatchBatch(CheckoutFlow checkoutFlow, String featureKey, String variantValue, int times) {
        flagProvider.set(featureKey, variantValue);
        for (int i = 0; i < times; i++) {
            checkoutFlow.execute();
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
