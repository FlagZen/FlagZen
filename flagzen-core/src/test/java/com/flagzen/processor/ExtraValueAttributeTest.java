package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;

/**
 * A value attribute that does not match the feature's type is an error even when the
 * matching attribute is also present. Before, the wrong one was silently ignored, so
 * {@code @Variant(value = "b", intValue = 5)} on a STRING feature compiled and the author's
 * {@code 5} meant nothing.
 */
class ExtraValueAttributeTest {

    @ParameterizedTest(name = "{0} feature with {1}")
    @CsvSource(delimiter = '|', value = {
            "STRING  | value = \"b\", intValue = 5             | integer",
            "STRING  | value = \"b\", booleanValue = true      | boolean",
            "STRING  | booleanValue = true                   | boolean",
            "INT     | intValue = 1, value = \"x\"             | string",
            "LONG    | longValue = 1L, doubleValue = @CloseTo(1.0) | double",
            "BOOLEAN | booleanValue = true, longValue = 2L    | long",
            "DOUBLE  | doubleValue = @CloseTo(1.0), intValue = 1 | integer"
    })
    void aValueAttributeOfAnotherTypeIsAnErrorEvenBesideTheRightOne(String type, String attributes,
                                                                     String wrongLabel) {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.F", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "f", type = FeatureType.%s, fallback = FallbackStrategy.NOOP)
                        public interface F { String go(); }
                        """.formatted(type)),
                JavaFileObjects.forSourceString("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Variant(%s, of = F.class)
                        public class B implements F { public String go() { return "b"; } }
                        """.formatted(attributes)));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Type mismatch on variant B for feature \"f\" (type " + type + ")");
        assertThat(compilation).hadErrorContaining(wrongLabel + " value attribute used");
    }
}
