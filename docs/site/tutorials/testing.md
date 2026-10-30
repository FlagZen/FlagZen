# Tutorial: Testing with FlagZen

Learn to write tests that pin feature flags to specific variants. By the end, you'll know how to test all branches of your feature flags without manual setup, and how FlagZen's test extension handles the wiring for you.

This tutorial assumes you've completed [Getting Started](getting-started.md). It uses the checkout example from [Your First Real Feature Flag](first-feature-flag.md).

## What You'll Learn

- Add the `flagzen-test` dependency
- Use `@ExtendWith(FlagZenExtension.class)` to enable testing
- Pin flags with `@PinFlag` on test methods
- Inject feature proxies directly into test methods
- Change a flag inside a test with the injected `TestFlagContext`
- Load flags from a properties file with `@FlagSource`
- Know which source wins when several apply

## Prerequisites

- Java 17+
- Gradle 7+
- JUnit 5
- A project with at least one `@Feature` interface (from a previous tutorial)

## Step 1: Add the Test Dependency

In your `build.gradle`, add `flagzen-test` to the test dependencies:

```gradle
dependencies {
    implementation("com.flagzen:flagzen-core:2.0.0")
    annotationProcessor("com.flagzen:flagzen-core:2.0.0")

    testImplementation("com.flagzen:flagzen-test:2.0.0")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.assertj:assertj-core:3.27.3")
}

test {
    useJUnitPlatform()
}
```

The `junit-jupiter` artifact includes the parameterized-test support that Step 7 uses. `useJUnitPlatform()` tells Gradle to run JUnit 5 tests.

Gradle will download the extension and all dependencies. The annotation processor runs only for main code, so keep your `@Feature` and `@Variant` types in `src/main`.

## Step 2: Write a Basic Test with a Pinned Flag

Create `src/test/java/com/example/checkout/CheckoutTest.java`:

```java
package com.example.checkout;

import com.flagzen.test.FlagZenExtension;
import com.flagzen.test.PinFlag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(FlagZenExtension.class)
class CheckoutTest {

    @Test
    @PinFlag(feature = "checkout-flow", variant = "CLASSIC")
    void classicCheckoutChargesTax(CheckoutFlow checkout) {
        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("CLASSIC");
        assertThat(result).contains("tax");
    }
}
```

Let's break this down:

- `@ExtendWith(FlagZenExtension.class)` tells JUnit 5 to use FlagZen's test support. The extension:
  - Creates an in-memory flag provider
  - Resolves feature proxies using that provider
  - Injects them into test method parameters
  - Cleans up after each test

- `@PinFlag(feature = "checkout-flow", variant = "CLASSIC")` sets the `checkout-flow` flag to `CLASSIC` for this test method.

- `void classicCheckoutChargesTax(CheckoutFlow checkout)` — the test method parameter `checkout` is the resolved proxy. JUnit 5 (via the extension) injects it. No setup code needed.

Run the test:

```bash
./gradlew test --tests CheckoutTest
```

The test passes. The `checkout` proxy was pinned to CLASSIC, so `processCheckout()` routed to `ClassicCheckout`.

## Step 3: Test Different Variants with Method-Level Pinning

Add more test methods to the same class. `@PinFlag` works on test methods only, so each method pins its own variant:

```java
@Test
@PinFlag(feature = "checkout-flow", variant = "STREAMLINED")
void streamlinedCheckoutUsesQuickPath(CheckoutFlow checkout) {
    String result = checkout.processCheckout(100.0);
    assertThat(result).contains("STREAMLINED");
    assertThat(result).contains("saved address");
}

@Test
@PinFlag(feature = "checkout-flow", variant = "PREMIUM")
void premiumCheckoutAppliesDiscount(CheckoutFlow checkout) {
    String result = checkout.processCheckout(100.0);
    assertThat(result).contains("PREMIUM");
    assertThat(result).contains("loyalty discount");
}
```

Each test method gets its own pinned variant. Run the class again:

```bash
./gradlew test --tests CheckoutTest
```

All three tests pass. Each used a different variant:

- Method 1: pinned to CLASSIC
- Method 2: pinned to STREAMLINED
- Method 3: pinned to PREMIUM

No manual dispatcher creation. No manual provider setup. The extension handled it.

## Step 4: Share Flag Values with a Class-Level @FlagSource

`@PinFlag` works on methods only. To give every test in a class the same flag values, load them from a properties file with `@FlagSource`.

Create `src/test/resources/tutorial/streamlined-checkout.properties`:

```properties
checkout-flow=STREAMLINED
```

Then reference it on the class. The value is a classpath resource path, with no `classpath:` prefix:

```java
import com.flagzen.test.FlagSource;

@ExtendWith(FlagZenExtension.class)
@FlagSource("tutorial/streamlined-checkout.properties")
class StreamlinedCheckoutTests {

    @Test
    void minimalCartWorks(CheckoutFlow checkout) {
        String result = checkout.processCheckout(1.0);
        assertThat(result).contains("STREAMLINED").contains("$1.0");
    }

    @Test
    void largeCartWorks(CheckoutFlow checkout) {
        String result = checkout.processCheckout(5000.0);
        assertThat(result).contains("STREAMLINED").contains("$5000");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    void pinFlagOverridesFlagSource(CheckoutFlow checkout) {
        // This test uses PREMIUM, overriding the STREAMLINED value from the file
        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("PREMIUM");
        assertThat(result).contains("loyalty discount");
    }
}
```

Key points:

- `FlagSource.value` is a single `String`. One annotation names one file.
- The first two tests read `checkout-flow=STREAMLINED` from the file.
- The third test has its own `@PinFlag`, which overrides the file value.
- Priority: `@PinFlag` on the method > `@FlagSource` > empty provider

Run the class:

```bash
./gradlew test --tests StreamlinedCheckoutTests
```

All three tests pass.

## Step 5: Change a Flag Inside a Test with TestFlagContext

To change a flag in the middle of a test, inject the `TestFlagContext` that the extension created for this test. It is an instance, so you call `pin` on the parameter, not on the class:

```java
import com.flagzen.test.TestFlagContext;

@ExtendWith(FlagZenExtension.class)
class DynamicPinTest {

    @Test
    void changeVariantWithinTest(TestFlagContext context, CheckoutFlow checkout) {
        // No @PinFlag and no @FlagSource: the provider starts empty.
        // Pin the flag programmatically on the injected context.
        context.pin("checkout-flow", "CLASSIC");
        String classic = checkout.processCheckout(100.0);
        assertThat(classic).contains("CLASSIC");

        context.pin("checkout-flow", "PREMIUM");
        String premium = checkout.processCheckout(100.0);
        assertThat(premium).contains("PREMIUM");

        // The same checkout proxy routed to two implementations
        // because the pinned value changed between the calls.
    }
}
```

`context.pin(key, value)` sets a flag value for the current test. The injected `checkout` proxy and the `context` share one provider, so a pin takes effect on the next call. A pin made inside the test runs after the `@PinFlag` and `@FlagSource` values were applied, so it overrides them.

This is useful to test state transitions: "First call CLASSIC, then switch to PREMIUM, then verify the behavior changed."

Run it:

```bash
./gradlew test --tests DynamicPinTest
```

It passes. You changed the flag twice in one test method, and the proxy routed to the correct variant each time.

## Step 6: Choose a Different File for One Method

A `@FlagSource` on a test method replaces the one on the class. Create `src/test/resources/tutorial/classic-checkout.properties` and `src/test/resources/tutorial/premium-checkout.properties`, each with one line:

```properties
checkout-flow=CLASSIC
```

```properties
checkout-flow=PREMIUM
```

Use them like this:

```java
import org.junit.jupiter.api.Nested;

@ExtendWith(FlagZenExtension.class)
@FlagSource("tutorial/classic-checkout.properties")
class MethodFlagSourceTest {

    @Test
    void classFileApplies(CheckoutFlow checkout) {
        assertThat(checkout.processCheckout(100.0)).contains("CLASSIC");
    }

    @Test
    @FlagSource("tutorial/premium-checkout.properties")
    void methodFileReplacesClassFile(CheckoutFlow checkout) {
        assertThat(checkout.processCheckout(100.0)).contains("PREMIUM");
    }

    @Nested
    class WithoutOwnFlagSource {

        @Test
        void enclosingClassFileApplies(CheckoutFlow checkout) {
            assertThat(checkout.processCheckout(100.0)).contains("CLASSIC");
        }
    }
}
```

When several `@FlagSource` annotations could apply, the most specific one wins:

1. `@FlagSource` on the test method
2. `@FlagSource` on the test class
3. For a `@Nested` class without its own `@FlagSource`, the nearest enclosing class that has one

The winning file replaces the others. Files are not merged. `@PinFlag` still overrides values from any `@FlagSource`.

## Step 7: Run a Test for Every Variant

To exercise every variant with one test body, use a JUnit parameterized test and pin the flag from the injected context. JUnit fills the first parameter from the argument source. FlagZen fills the others:

```java
import com.flagzen.test.TestFlagContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(FlagZenExtension.class)
class AllVariantsTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"CLASSIC", "STREAMLINED", "PREMIUM"})
    void allVariantsWork(String variantName, TestFlagContext context, CheckoutFlow checkout) {
        context.pin("checkout-flow", variantName);

        String result = checkout.processCheckout(100.0);
        assertThat(result).startsWith(variantName);
    }
}
```

This runs the same test three times, once for each variant. Every variant gets exercised.

## Step 8: Test Flag Priority

Here is a test that verifies the priority order: a pin inside the test > `@PinFlag` > `@FlagSource` > empty provider.

Create `src/test/java/com/example/checkout/FlagPriorityTest.java`:

```java
package com.example.checkout;

import com.flagzen.test.FlagSource;
import com.flagzen.test.FlagZenExtension;
import com.flagzen.test.PinFlag;
import com.flagzen.test.TestFlagContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(FlagZenExtension.class)
@FlagSource("tutorial/classic-checkout.properties")
class FlagPriorityTest {

    @Test
    void flagSourceIsActive(CheckoutFlow checkout) {
        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("CLASSIC");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    void pinFlagOverridesFlagSource(CheckoutFlow checkout) {
        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("PREMIUM");
        assertThat(result).doesNotContain("CLASSIC");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "STREAMLINED")
    void contextPinOverridesAll(TestFlagContext context, CheckoutFlow checkout) {
        // A pin made inside the test runs last, so it wins
        context.pin("checkout-flow", "PREMIUM");

        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("PREMIUM");
        assertThat(result).doesNotContain("STREAMLINED");
    }
}
```

Run these:

```bash
./gradlew test --tests FlagPriorityTest
```

All three pass. This demonstrates the complete priority chain.

## Step 9: Verify Your Test Setup

Here's a final comprehensive test that exercises the full feature:

```java
package com.example.checkout;

import com.flagzen.test.FlagZenExtension;
import com.flagzen.test.PinFlag;
import com.flagzen.test.TestFlagContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(FlagZenExtension.class)
class CheckoutComprehensiveTest {

    @Test
    @PinFlag(feature = "checkout-flow", variant = "CLASSIC")
    void classicCheckoutFullFlow(CheckoutFlow checkout) {
        double cartTotal = 99.99;
        String result = checkout.processCheckout(cartTotal);

        assertThat(result)
            .contains("CLASSIC CHECKOUT")
            .contains("tax")
            .contains("$99.99")
            .contains("confirmation to email");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "STREAMLINED")
    void streamlinedCheckoutQuicker(CheckoutFlow checkout) {
        double cartTotal = 99.99;
        String result = checkout.processCheckout(cartTotal);

        assertThat(result)
            .contains("STREAMLINED CHECKOUT")
            .contains("saved address")
            .contains("One-click");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    void premiumCheckoutHighValue(CheckoutFlow checkout) {
        double cartTotal = 99.99;
        String result = checkout.processCheckout(cartTotal);

        assertThat(result)
            .contains("PREMIUM CHECKOUT")
            .contains("loyalty discount")
            .contains("Free shipping");
    }

    @Test
    void multipleVariantsInOneTest(TestFlagContext context, CheckoutFlow checkout) {
        context.pin("checkout-flow", "CLASSIC");
        String classic = checkout.processCheckout(50.0);
        assertThat(classic).contains("CLASSIC");

        context.pin("checkout-flow", "PREMIUM");
        String premium = checkout.processCheckout(50.0);
        assertThat(premium).contains("PREMIUM");

        // Changing the flag changed the behavior
        assertThat(classic).doesNotContain("loyalty discount");
        assertThat(premium).contains("loyalty discount");
    }
}
```

Run the full test suite:

```bash
./gradlew test
```

All tests pass. You're now testing multiple variants of a single feature with minimal boilerplate.

## Key Takeaways

1. **@ExtendWith(FlagZenExtension.class)** enables all FlagZen testing features. It's the entry point.

2. **@PinFlag** on a test method sets a flag value for that test. It is repeatable, so one method can pin several features.

3. **Feature injection** — declare a feature parameter in your test method, and the extension injects the resolved proxy. No manual setup.

4. **TestFlagContext** is injected as a test method parameter. Call `pin` on it to change flags within a test. Useful for testing state transitions and parameterized tests.

5. **@FlagSource** loads flags from one properties file per class or method. Share a set of values across many tests.

6. **Priority** — a pin made inside the test > method `@PinFlag` > `@FlagSource` > empty provider.

## What's Next

- **Need to deploy and control flags in production?** See [flagzen-env](https://github.com/FlagZen/FlagZen/blob/main/flagzen-env/README.md) for environment variable support.
- **Using Spring?** See [flagzen-spring](https://github.com/FlagZen/FlagZen/blob/main/flagzen-spring/README.md) to integrate with Spring Boot.
- **Want to understand the runtime dispatch?** See [Architecture](https://github.com/FlagZen/FlagZen/blob/main/docs/feature/flagzen/design/architecture-design.md) for how compile-time proxy generation enables zero-reflection dispatch.
- **Testing multiple features?** Put several `@PinFlag` annotations on one test method. `@PinFlags` is the container Java creates for them.

Happy testing!
