package com.flagzen.examples.hooks;

import com.flagzen.hooks.UsageSnapshot;
import com.flagzen.spi.DispatchOutcome;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Exports a {@link UsageSnapshot} as Prometheus text-exposition lines. The snapshot is
 * a plain immutable value, so any other format (JSON, Micrometer gauges, a log line)
 * is a similar loop over {@code snapshot.features()}.
 */
public final class UsageExporter {

    private UsageExporter() {
    }

    public static List<String> toPrometheusLines(UsageSnapshot snapshot) {
        List<String> lines = new ArrayList<>();
        // TreeMap: a stable, sorted export regardless of map iteration order
        new TreeMap<>(snapshot.features()).forEach((featureKey, usage) -> {
            new TreeMap<>(usage.variantCounts()).forEach((variant, count) ->
                    lines.add(line("flagzen_variant_dispatch_total", featureKey, "variant", variant, count)));
            new TreeMap<DispatchOutcome, Long>(usage.outcomeCounts()).forEach((outcome, count) ->
                    lines.add(line("flagzen_outcome_dispatch_total", featureKey, "outcome", outcome.name(), count)));
        });
        return lines;
    }

    private static String line(String metric, String featureKey, String labelName, String labelValue, long count) {
        return metric + "{feature=\"" + featureKey + "\"," + labelName + "=\"" + labelValue + "\"} " + count;
    }
}
