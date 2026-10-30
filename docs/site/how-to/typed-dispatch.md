# How to Use Typed Dispatch

Dispatch variants based on non-string flag values: integers, longs, booleans, and doubles.

## Goal

Route method calls to variant implementations selected by numeric or boolean flag values instead of strings.

## Prerequisites

- FlagZen basics: `@Feature`, `@Variant`, `FeatureDispatcher`
- Supported types: `INT`, `LONG`, `BOOLEAN`, `DOUBLE`

## Steps

### 1. Define the feature with a type

Specify the flag value type in the `@Feature` annotation:

```java
@Feature(value = "max-retries", type = FeatureType.INT)
public interface RetryStrategy {
    int getMaxRetries();
}
```

### 2. Create variants with typed values

Use the corresponding value field on `@Variant`:

```java
@Variant(intValue = 3, of = RetryStrategy.class)
public class ConservativeRetry implements RetryStrategy {
    @Override
    public int getMaxRetries() { return 3; }
}

@Variant(intValue = 10, of = RetryStrategy.class)
public class AggressiveRetry implements RetryStrategy {
    @Override
    public int getMaxRetries() { return 10; }
}
```

### 3. Provide the flag value as a number

Providers return flag values as strings, and FlagZen parses them to the feature type. This
sketch uses a map-backed provider:

```java
Map<String, String> flags = new ConcurrentHashMap<>();
FlagProvider provider = key -> Optional.ofNullable(flags.get(key));

flags.put("max-retries", "10");  // String is parsed to int
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
RetryStrategy strategy = dispatcher.resolve(RetryStrategy.class);
strategy.getMaxRetries(); // 10 -> AggressiveRetry variant
```

### 4. For DOUBLE flags, declare the value with `@CloseTo`

A `DOUBLE` variant declares its value through `@CloseTo`, whose attributes are `value`
and `delta` (default `1e-10`):

```java
@Feature(value = "discount-rate", type = FeatureType.DOUBLE)
public interface Discount {
    double rate();
}

@Variant(doubleValue = @CloseTo(value = 0.15), of = Discount.class)
public class PremiumDiscount implements Discount {
    @Override
    public double rate() { return 0.15; }
}
```

Matching is EXACT by default. A feature whose variants declare no `order` gets a
map-based proxy that looks the flag value up directly, so only `0.15` reaches
`PremiumDiscount`:

```java
flags.put("discount-rate", "0.15");
Discount d = dispatcher.resolve(Discount.class);
d.rate(); // PremiumDiscount

flags.put("discount-rate", "0.14");  // does NOT match: lookup is exact
d.rate();                            // throws UnmatchedVariantException (default fallback)
```

To have `delta` honoured, declare an explicit `order` on the variants. That selects the
ordered proxy, which evaluates the variants in order and compares within each `delta`:

```java
@Variant(doubleValue = @CloseTo(value = 0.15, delta = 0.01), of = Discount.class, order = 1)
public class PremiumDiscount implements Discount {
    @Override
    public double rate() { return 0.15; }
}
```

```java
flags.put("discount-rate", "0.14");  // within 0.01 of 0.15
dispatcher.resolve(Discount.class).rate(); // PremiumDiscount
```

Two more exact-match consequences worth knowing: `0.0` and `-0.0` are different keys, and
a flag value differing from the declared value in its last bit does not match and falls
back per the feature's declared strategy.

### 5. Extend a typed feature from another module

A typed feature reaches a variant compiled elsewhere exactly as a string-valued one
does. The module setup is in [How to Implement a Feature's Variants in Another
Module](cross-module-variants.md). Put the `@Feature` interface in one module and the `@Variant` in another that
depends on it; the annotation processor announces the variant from its own module and the
feature's proxy picks it up at startup. This works for `INT`, `LONG`, `BOOLEAN` and
`DOUBLE`, and for the `@WhenTrue` / `@WhenFalse` boolean sugar.

A cross-module `DOUBLE` contribution carries only its value, never an `order`, so it
always matches exactly — the ordered path above is available only inside the feature's own
module.

Two rules keep the composition honest:

- The contributing module's own build fails when a `@Variant` declares an attribute that
  does not match the target feature's declared type — for example a string `value` for an
  `INT` feature. The error names the variant and the attribute to use instead.
- Startup refuses a contributed key that is not the canonical form of a value of the
  declared type: `"01"` or `"+1"` for an `INT` feature, `"yes"` for a `BOOLEAN` one. The
  refusal names the feature, the flag, the contributing class, the key and its canonical
  form. This is what an operator meets after leaving a module compiled against an earlier,
  string-valued edition of the feature on the classpath. Use the typed `@Variant`
  attribute and recompile, or, for a hand-written `VariantContribution`, build the key with
  `com.flagzen.spi.VariantKey`.

## Result

The proxy parses the flag value to the declared type and dispatches to the matching variant, with no string matching logic needed.

## See Also

- [Reference: FeatureType](../reference/annotations.md#featuretype-enum) — all supported types
- [Reference: @CloseTo](../reference/annotations.md#closeto) — double approximate matching
- [How-to: Multi-Value Variants](multi-value-variants.md) — map multiple values to one variant
