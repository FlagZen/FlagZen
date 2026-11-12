# flagzen-test

[![Javadoc](https://javadoc.io/badge2/com.flagzen/flagzen-test/javadoc.svg)](https://javadoc.io/doc/com.flagzen/flagzen-test)

JUnit 5 extension for testing FlagZen feature flags with pinned values and properties-file flag sources.

## Installation

```gradle
dependencies {
    testImplementation("com.flagzen:flagzen-test:2.0.0")
}
```

Requires Java 17+.

## Usage

```java
@ExtendWith(FlagZenExtension.class)
class CheckoutTest {
    @Test
    @PinFlag(feature = "checkout-flow", variant = "STREAMLINED")
    void usesStreamlinedFlow(CheckoutFlow flow) {
        assertEquals("streamlined", flow.execute());
    }
}
```

Use `@FlagSource("flags.properties")` on a test class or method to load flag values from a classpath properties file. A `@PinFlag` overrides it.

`TestFlagContext` and feature parameters also work in `@BeforeAll` methods and test-class constructors. They get a class-scope context, loaded from the class-level `@FlagSource` (including the `@Nested` enclosing walk) and shared by every test of the class. Method-level `@PinFlag` and `@FlagSource` apply to each test's own context only. See [flagzen-examples](../flagzen-examples) for complete testing examples.

## API Overview

| Type | Description |
| --- | --- |
| `FlagZenExtension` | JUnit 5 extension -- registers a test `FlagProvider` and resolves `@Feature` parameters |
| `@PinFlag` | Pins a flag key to a fixed variant for one test method |
| `@PinFlags` | Repeatable container for multiple `@PinFlag` annotations |
| `@FlagSource` | Loads flag values from a classpath properties file, for a test method, class or `@Nested` class |
| `TestFlagContext` | Programmatic access to the test flag provider within a test |

## See Also

- [flagzen-core](../flagzen-core/README.md) -- core annotations and dispatcher
- [flagzen-examples](../flagzen-examples/README.md) -- runnable testing examples
