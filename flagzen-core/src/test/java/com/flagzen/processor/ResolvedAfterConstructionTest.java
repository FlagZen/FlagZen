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
 * variant instance exists, and {@link DispatchOutcome#DEFAULT_VARIANT} only once the default
 * instance exists. A variant or default whose constructor throws propagates its exception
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
        DispatchHarness harness = DispatchHarness.of(compile(type, attributes));
        List<DispatchEvent> events = new ArrayList<>();

        assertThatThrownBy(() -> harness.dispatchEach("p.F", "go", events::add, "1"))
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasRootCauseMessage("boom");
        assertThat(events).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "string map     | STRING | value = \"1\"",
            "string ordered | STRING | value = \"1\", order = 1",
            "int map        | INT    | intValue = 1",
            "int ordered    | INT    | intValue = 1, order = 1"
    })
    void aVariantBesideOneWithAThrowingConstructorStillResolvesAndEmitsItsEvent(String label, String type, String attributes) {
        DispatchHarness harness = DispatchHarness.of(compile(type, attributes));
        List<DispatchEvent> events = new ArrayList<>();

        harness.dispatchEach("p.F", "go", events::add, "2");

        assertThat(events).extracting(DispatchEvent::outcome).containsExactly(DispatchOutcome.RESOLVED);
    }

    private static Compilation compileWithThrowingDefault(String type, String variantAttributes) {
        return javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.F", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "f", type = FeatureType.%s) public interface F { String go(); }
                        """.formatted(type)),
                JavaFileObjects.forSourceString("p.Fine", """
                        package p;
                        import com.flagzen.*;
                        @Variant(%s, of = F.class)
                        public class Fine implements F { public String go() { return "fine"; } }
                        """.formatted(variantAttributes)),
                JavaFileObjects.forSourceString("p.BoomDefault", """
                        package p;
                        import com.flagzen.*;
                        @DefaultVariant(of = F.class)
                        public class BoomDefault implements F {
                            public BoomDefault() { throw new IllegalStateException("default boom"); }
                            public String go() { return "default"; }
                        }
                        """));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "string map     | STRING | value = \"1\"",
            "string ordered | STRING | value = \"1\", order = 1",
            "int map        | INT    | intValue = 1",
            "int ordered    | INT    | intValue = 1, order = 1"
    })
    void aThrowingDefaultConstructorPropagatesAndEmitsNoEvent(String label, String type, String attributes) {
        DispatchHarness harness = DispatchHarness.of(compileWithThrowingDefault(type, attributes));
        List<DispatchEvent> events = new ArrayList<>();

        assertThatThrownBy(() -> harness.dispatchEach("p.F", "go", events::add, "7"))
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasRootCauseMessage("default boom");
        assertThat(events).isEmpty();
    }
}
