package com.flagzen.openfeature;

import com.flagzen.EvaluationContext;
import dev.openfeature.sdk.MutableContext;
import dev.openfeature.sdk.Value;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests {@link EvaluationContextMapper} attribute mapping at the OpenFeature adapter boundary.
 */
class EvaluationContextMapperTest {

    private static MutableContext map(String key, Object value) {
        EvaluationContext context = EvaluationContext.builder()
                .targetingKey("user-1")
                .attribute(key, value)
                .build();
        return EvaluationContextMapper.toOpenFeatureContext(context);
    }

    @Test
    void skipsNullValuedAttributeInsteadOfFailing() {
        MutableContext mapped = map("nullAttr", null);

        assertThat(mapped.getTargetingKey()).isEqualTo("user-1");
        assertThat(mapped.keySet()).doesNotContain("nullAttr");
    }

    @Test
    void mapsLongThatFitsIntAsInteger() {
        Value value = map("n", 42L).getValue("n");

        assertThat(value.isNumber()).isTrue();
        assertThat(value.asInteger()).isEqualTo(42);
    }

    @Test
    void doesNotOverflowEpochMillis() {
        long epochMillis = 1_761_800_000_000L;

        Value value = map("ts", epochMillis).getValue("ts");

        assertThat(value.asDouble()).isEqualTo((double) epochMillis);
    }

    static Stream<Arguments> longsNotExactlyRepresentableAsDouble() {
        return Stream.of(
                Arguments.of(Long.MAX_VALUE),
                Arguments.of((1L << 53) + 1),
                Arguments.of(-(1L << 53) - 1)
        );
    }

    @ParameterizedTest(name = "long {0} maps to its exact string form")
    @MethodSource("longsNotExactlyRepresentableAsDouble")
    void mapsLongNotExactlyRepresentableAsString(long number) {
        Value value = map("big", number).getValue("big");

        assertThat(value.isString()).isTrue();
        assertThat(value.asString()).isEqualTo(Long.toString(number));
    }
}
