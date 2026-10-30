package com.flagzen;

import java.util.function.Supplier;

/**
 * {@link ContextCarrier} backed by a {@link ThreadLocal}. Correct on every Java 17+
 * runtime, for platform and virtual threads alike.
 */
final class ThreadLocalContextCarrier implements ContextCarrier {

    private final ThreadLocal<EvaluationContext> current = new ThreadLocal<>();

    @Override
    public EvaluationContext current() {
        return current.get();
    }

    @Override
    public void set(EvaluationContext context) {
        current.set(context);
    }

    @Override
    public void clear() {
        current.remove();
    }

    @Override
    public <T> T call(EvaluationContext context, Supplier<T> block) {
        EvaluationContext previous = current.get();
        current.set(context);
        try {
            return block.get();
        } finally {
            if (previous == null) {
                current.remove();
            } else {
                current.set(previous);
            }
        }
    }
}
