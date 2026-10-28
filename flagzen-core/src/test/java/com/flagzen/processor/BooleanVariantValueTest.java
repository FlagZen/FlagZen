package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;

/**
 * Unit test: {@code @Variant(booleanValue = ...)} takes a real {@code boolean}, so an
 * invalid boolean such as "yes" cannot be written at all, and both values reach the
 * generated metadata under their canonical keys.
 */
class BooleanVariantValueTest {

    @Test
    void booleanVariantsAreDeclaredWithBooleanLiterals() {
        JavaFileObject feature = JavaFileObjects.forSourceString("com.example.DarkMode", """
                package com.example;

                import com.flagzen.Feature;
                import com.flagzen.FeatureType;

                @Feature(value = "dark-mode", type = FeatureType.BOOLEAN)
                public interface DarkMode {
                }
                """);
        JavaFileObject on = JavaFileObjects.forSourceString("com.example.DarkOn", """
                package com.example;

                import com.flagzen.Variant;

                @Variant(booleanValue = true, of = DarkMode.class)
                public class DarkOn implements DarkMode {
                }
                """);
        JavaFileObject off = JavaFileObjects.forSourceString("com.example.DarkOff", """
                package com.example;

                import com.flagzen.Variant;

                @Variant(booleanValue = false, of = DarkMode.class)
                public class DarkOff implements DarkMode {
                }
                """);

        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(feature, on, off);

        assertThat(compilation).succeeded();
        assertThat(compilation)
                .generatedSourceFile("com.example.DarkMode_FlagZenMetadata")
                .contentsAsUtf8String()
                .containsMatch("\"true\", .*DarkOn");
        assertThat(compilation)
                .generatedSourceFile("com.example.DarkMode_FlagZenMetadata")
                .contentsAsUtf8String()
                .containsMatch("\"false\", .*DarkOff");
    }

    @Test
    void aStringBooleanValueNoLongerCompiles() {
        JavaFileObject feature = JavaFileObjects.forSourceString("com.example.DarkMode", """
                package com.example;

                import com.flagzen.Feature;
                import com.flagzen.FeatureType;

                @Feature(value = "dark-mode", type = FeatureType.BOOLEAN)
                public interface DarkMode {
                }
                """);
        JavaFileObject yes = JavaFileObjects.forSourceString("com.example.DarkYes", """
                package com.example;

                import com.flagzen.Variant;

                @Variant(booleanValue = "yes", of = DarkMode.class)
                public class DarkYes implements DarkMode {
                }
                """);

        assertThat(javac().withProcessors(new FlagZenProcessor()).compile(feature, yes)).failed();
    }
}
