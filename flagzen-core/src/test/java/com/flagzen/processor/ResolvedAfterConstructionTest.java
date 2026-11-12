package com.flagzen.processor;

import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchOutcome;
import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A generated proxy reports {@link DispatchOutcome#RESOLVED} only once the matched
 * variant instance exists. A variant whose constructor throws propagates its exception
 * and emits no event, in the map-based and the ordered proxy alike.
 */
class ResolvedAfterConstructionTest {

    private static Compilation compile(String type, String variantAttributes) {
        return javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.F", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "f", type = FeatureType.%s) public interface F { String go(); }
                        """.formatted(type)),
                JavaFileObjects.forSourceString("p.Boom", """
                        package p;
                        import com.flagzen.*;
                        @Variant(%s, of = F.class)
                        public class Boom implements F {
                            public Boom() { throw new IllegalStateException("boom"); }
                            public String go() { return "boom"; }
                        }
                        """.formatted(variantAttributes)),
                JavaFileObjects.forSourceString("p.Fine", """
                        package p;
                        import com.flagzen.*;
                        @Variant(%s, of = F.class)
                        public class Fine implements F { public String go() { return "fine"; } }
                        """.formatted(variantAttributes.replace("\"1\"", "\"2\"").replace("= 1", "= 2"))));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "string map     | STRING | value = \"1\"",
            "string ordered | STRING | value = \"1\", order = 1",
            "int map        | INT    | intValue = 1",
            "int ordered    | INT    | intValue = 1, order = 1"
    })
    void aThrowingVariantConstructorPropagatesAndEmitsNoEvent(String label, String type, String attributes) {
        Compilation compilation = compile(type, attributes);
        DispatchHarness harness = DispatchHarness.of(compilation);
        List<DispatchEvent> events = new ArrayList<>();

        assertThatThrownBy(() -> harness.dispatchEach("p.F", "go", events::add, "1"))
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasRootCauseMessage("boom");
        assertThat(events).isEmpty();

        harness.dispatchEach("p.F", "go", events::add, "2");
        assertThat(events).extracting(DispatchEvent::outcome).containsExactly(DispatchOutcome.RESOLVED);
    }
}
