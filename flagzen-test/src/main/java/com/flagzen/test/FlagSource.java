package com.flagzen.test;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Loads flag values from a classpath properties file for the annotated test class or method.
 * Resolution order: the test method, then the nearest annotated class, walking from the
 * test class outward through enclosing classes (for {@code @Nested} tests). The first match
 * wins; files are not merged.
 * Properties file format: {@code flag.key=variant.value} (one per line).
 *
 * <p>Priority: {@link PinFlag} > {@link FlagSource} > default provider.</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface FlagSource {

    /**
     * Classpath resource path to the properties file.
     */
    String value();
}
