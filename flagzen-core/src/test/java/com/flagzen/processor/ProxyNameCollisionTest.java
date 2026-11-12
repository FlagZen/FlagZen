package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;

/**
 * The proxy naming scheme keeps a top-level interface's name verbatim and flattens a
 * nested one, so a top-level {@code Outer_Checkout} and a nested {@code Outer.Checkout}
 * in one package meet on one generated name. That is a clear compile error naming both
 * features, not a {@code FilerException} about a file the author never wrote.
 */
class ProxyNameCollisionTest {

    @Test
    void aTopLevelAndANestedFeatureMappingToOneProxyNameIsACompileErrorNamingBoth() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.Outer_Checkout", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "a", fallback = FallbackStrategy.NOOP)
                        public interface Outer_Checkout { String go(); }
                        """),
                JavaFileObjects.forSourceString("p.Outer", """
                        package p;
                        import com.flagzen.*;
                        public class Outer {
                            @Feature(value = "b", fallback = FallbackStrategy.NOOP)
                            public interface Checkout { String go(); }
                        }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("p.Outer.Checkout and p.Outer_Checkout");
        assertThat(compilation).hadErrorContaining("p.Outer_Checkout_FlagZenProxy");
    }
}
