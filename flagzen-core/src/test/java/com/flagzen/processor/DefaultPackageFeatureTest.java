package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import java.io.IOException;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A {@code @Feature} in the default package is supported: its metadata is listed in the
 * service file under its binary name, which in the default package has no leading dot,
 * so {@code ServiceLoader} can load it and the feature dispatches.
 */
class DefaultPackageFeatureTest {

    private static Compilation compile() {
        return javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("F", """
                        import com.flagzen.*;
                        @Feature(value = "f", fallback = FallbackStrategy.NOOP) public interface F { String go(); }
                        """),
                JavaFileObjects.forSourceString("A", """
                        import com.flagzen.*;
                        @Variant(value = "a", of = F.class)
                        public class A implements F { public String go() { return "A"; } }
                        """));
    }

    @Test
    void theMetadataServiceEntryIsTheBinaryNameWithoutALeadingDot() throws IOException {
        Compilation compilation = compile();

        assertThat(compilation).succeeded();
        JavaFileObject serviceFile = compilation.generatedFile(StandardLocation.CLASS_OUTPUT,
                "META-INF/services/com.flagzen.spi.FeatureMetadata").orElseThrow();
        assertThat(serviceFile.getCharContent(true).toString().lines()).containsExactly("F_FlagZenMetadata");
    }

    @Test
    void aDefaultPackageFeatureDispatchesThroughServiceLoader() {
        assertThat(DispatchHarness.of(compile()).dispatch("F", "go", "a")).isEqualTo("A");
    }
}
