package com.flagzen.examples.howto.evaluationcontext;

import com.flagzen.EvaluationContext;
import com.flagzen.spi.FlagProvider;
import java.util.Optional;

public class MyFlagProvider implements FlagProvider {
    @Override
    public Optional<String> getString(String key) {
        return Optional.of("STANDARD");
    }

    @Override
    public Optional<String> getString(String key, EvaluationContext context) {
        String userId = context.targetingKey();
        String plan = (String) context.attributes().get("plan");

        // Use userId and plan to decide variant
        if ("enterprise".equals(plan)) {
            return Optional.of("PREMIUM");
        }
        return Optional.of("STANDARD");
    }
}
