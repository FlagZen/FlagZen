package com.flagzen.hooks.bounded;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.hooks.UsageSnapshot;
import com.flagzen.hooks.UsageStatisticsCollector;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ADR-028 memory model, end to end: per-variant counters stay bounded by the declared
 * variants even when a condition-ordered feature is fed per-user numbers. The generated
 * proxy reports the matched variant's declared value (or, for a condition-only variant,
 * its class name) as {@code variantValue}, never the raw flag value (ADR-026 amendment
 * 2026-10-30), so 10,000 distinct raw values open one counter per variant at most.
 */
class BoundedVariantCountersTest {

    @Test
    void tenThousandDistinctRawValuesOpenCountersOnlyForTheDeclaredVariants() {
        UsageStatisticsCollector collector = new UsageStatisticsCollector();
        AtomicReference<String> quota = new AtomicReference<>();
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c
                .provider(key -> Optional.ofNullable(quota.get()))
                .hook(collector));
        RequestQuota feature = dispatcher.resolve(RequestQuota.class);

        quota.set("10");
        feature.tier();
        for (int i = 0; i < 10_000; i++) {
            quota.set(String.valueOf(100 + i));
            feature.tier();
            quota.set(String.valueOf(-1 - i));
            feature.tier();
        }

        UsageSnapshot.FeatureUsage usage = collector.snapshot().features().get("request-quota");
        assertThat(usage.variantCounts()).isEqualTo(Map.of(
                "10", 1L,
                "100", 10_000L,
                QuotaVariants.Unlimited.class.getCanonicalName(), 10_000L));
    }
}
