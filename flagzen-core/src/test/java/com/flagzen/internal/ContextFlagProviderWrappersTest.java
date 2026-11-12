package com.flagzen.internal;

import com.flagzen.EvaluationContext;
import com.flagzen.spi.ContextAccessor;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.function.BiFunction;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the two {@link FlagProvider} wrappers the dispatcher hands to proxies.
 * Every one of the ten provider methods is exercised, and the delegate overrides every
 * method with a distinct answer, so a wrapper that fell back to a {@link FlagProvider}
 * default method (and so bypassed a provider's override) is caught.
 *
 * <p>Test Budget: 4 behaviors x 10 provider methods (parametrized), plus accessor
 * priority ordering.
 */
class ContextFlagProviderWrappersTest {

    private static final EvaluationContext SCOPED = ctx("scoped");

    /** One provider call, as a generated proxy would make it. */
    private record Call(String name, BiFunction<FlagProvider, EvaluationContext, Object> invoke) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Arguments> calls() {
        return Stream.of(
                call("getString(k)", (p, c) -> p.getString("k")),
                call("getString(k,ctx)", (p, c) -> p.getString("k", c)),
                call("getInt(k)", (p, c) -> p.getInt("k")),
                call("getInt(k,ctx)", (p, c) -> p.getInt("k", c)),
                call("getLong(k)", (p, c) -> p.getLong("k")),
                call("getLong(k,ctx)", (p, c) -> p.getLong("k", c)),
                call("getDouble(k)", (p, c) -> p.getDouble("k")),
                call("getDouble(k,ctx)", (p, c) -> p.getDouble("k", c)),
                call("getBoolean(k)", (p, c) -> p.getBoolean("k")),
                call("getBoolean(k,ctx)", (p, c) -> p.getBoolean("k", c)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("calls")
    void boundWrapperAlwaysUsesTheBoundContext(Call call) {
        RecordingProvider delegate = new RecordingProvider();
        FlagProvider bound = new BoundContextFlagProvider(delegate, ctx("bound"));

        Object result = call.invoke().apply(bound, SCOPED);

        assertThat(delegate.calls).containsExactly(withContext(call, "bound"));
        assertThat(result).isEqualTo(delegate.answerFor(withContext(call, "bound")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("calls")
    void resolvingWrapperPrefersTheAccessorOverScopedAndDefault(Call call) {
        RecordingProvider delegate = new RecordingProvider();
        FlagProvider resolving = new ContextResolvingFlagProvider(delegate,
                List.of(accessor(null), accessor("accessor")), ctx("default"));

        Object result = call.invoke().apply(resolving, SCOPED);

        assertThat(delegate.calls).containsExactly(withContext(call, "accessor"));
        assertThat(result).isEqualTo(delegate.answerFor(withContext(call, "accessor")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("calls")
    void resolvingWrapperFallsBackToScopedThenDefault(Call call) {
        RecordingProvider delegate = new RecordingProvider();
        FlagProvider resolving = new ContextResolvingFlagProvider(delegate,
                List.of(accessor(null)), ctx("default"));

        Object result = call.invoke().apply(resolving, SCOPED);

        // A contextful call carries the scoped context; a contextless one gets the default.
        String expectedKey = call.name().endsWith(",ctx)") ? "scoped" : "default";
        assertThat(delegate.calls).containsExactly(withContext(call, expectedKey));
        assertThat(result).isEqualTo(delegate.answerFor(withContext(call, expectedKey)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("calls")
    void resolvingWrapperPassesThroughWhenNoSourceHasAContext(Call call) {
        RecordingProvider delegate = new RecordingProvider();
        FlagProvider resolving = new ContextResolvingFlagProvider(delegate, List.of(accessor(null)), null);

        Object result = call.invoke().apply(resolving, null);

        // A contextful call with a null scoped context degrades to the contextless method.
        String expected = call.name().replace(",ctx)", ")");
        assertThat(delegate.calls).containsExactly(expected);
        assertThat(result).isEqualTo(delegate.answerFor(expected));
    }

    @Test
    void resolvingWrapperConsultsAccessorsByAscendingPriorityNotRegistrationOrder() {
        RecordingProvider delegate = new RecordingProvider();
        FlagProvider resolving = new ContextResolvingFlagProvider(delegate,
                List.of(accessor("low", 10), accessor("high", -5), accessor("middle", 0)), null);

        resolving.getString("k");

        assertThat(delegate.calls).containsExactly("getString(k,high)");
    }

    @Test
    void resolvingWrapperKeepsRegistrationOrderBetweenAccessorsOfEqualPriority() {
        RecordingProvider delegate = new RecordingProvider();
        FlagProvider resolving = new ContextResolvingFlagProvider(delegate,
                List.of(accessor("first", 3), accessor("second", 3)), null);

        resolving.getString("k");

        assertThat(delegate.calls).containsExactly("getString(k,first)");
    }

    // --- Helpers ---

    private static Arguments call(String name, BiFunction<FlagProvider, EvaluationContext, Object> invoke) {
        return Arguments.of(new Call(name, invoke));
    }

    private static String withContext(Call call, String targetingKey) {
        return call.name().replace("(k)", "(k,ctx)").replace(",ctx)", "," + targetingKey + ")");
    }

    private static EvaluationContext ctx(String targetingKey) {
        return EvaluationContext.builder().targetingKey(targetingKey).build();
    }

    private static ContextAccessor accessor(String targetingKey) {
        return accessor(targetingKey, 0);
    }

    private static ContextAccessor accessor(String targetingKey, int priority) {
        return new ContextAccessor() {
            @Override
            public Optional<EvaluationContext> getContext() {
                return Optional.ofNullable(targetingKey).map(ContextFlagProviderWrappersTest::ctx);
            }

            @Override
            public int priority() {
                return priority;
            }
        };
    }

    /**
     * Overrides all ten methods, records each call, and answers with a value unique to
     * the method and the context, so the caller can tell which route was taken.
     */
    private static final class RecordingProvider implements FlagProvider {
        private final List<String> calls = new ArrayList<>();

        Object answerFor(String recorded) {
            int seed = recorded.hashCode();
            String type = recorded.substring(0, recorded.indexOf('('));
            return switch (type) {
                case "getString" -> Optional.of(recorded);
                case "getInt" -> OptionalInt.of(seed);
                case "getLong" -> OptionalLong.of(seed * 7L);
                case "getDouble" -> OptionalDouble.of(seed / 3.0);
                case "getBoolean" -> Optional.of(seed % 2 == 0);
                default -> throw new IllegalArgumentException(recorded);
            };
        }

        private Object record(String method, EvaluationContext context) {
            String recorded = context == null
                    ? method + "(k)"
                    : method + "(k," + context.targetingKey() + ")";
            calls.add(recorded);
            return answerFor(recorded);
        }

        @Override
        @SuppressWarnings("unchecked")
        public Optional<String> getString(String key) {
            return (Optional<String>) record("getString", null);
        }

        @Override
        @SuppressWarnings("unchecked")
        public Optional<String> getString(String key, EvaluationContext context) {
            return (Optional<String>) record("getString", context);
        }

        @Override
        @SuppressWarnings("unchecked")
        public Optional<Boolean> getBoolean(String key) {
            return (Optional<Boolean>) record("getBoolean", null);
        }

        @Override
        @SuppressWarnings("unchecked")
        public Optional<Boolean> getBoolean(String key, EvaluationContext context) {
            return (Optional<Boolean>) record("getBoolean", context);
        }

        @Override
        public OptionalInt getInt(String key) {
            return (OptionalInt) record("getInt", null);
        }

        @Override
        public OptionalInt getInt(String key, EvaluationContext context) {
            return (OptionalInt) record("getInt", context);
        }

        @Override
        public OptionalLong getLong(String key) {
            return (OptionalLong) record("getLong", null);
        }

        @Override
        public OptionalLong getLong(String key, EvaluationContext context) {
            return (OptionalLong) record("getLong", context);
        }

        @Override
        public OptionalDouble getDouble(String key) {
            return (OptionalDouble) record("getDouble", null);
        }

        @Override
        public OptionalDouble getDouble(String key, EvaluationContext context) {
            return (OptionalDouble) record("getDouble", context);
        }
    }
}
