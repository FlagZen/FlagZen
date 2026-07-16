@feature-flagzen-hooks
Feature: Unused variants caught at compile time
  As a Java developer who chose FlagZen for compile-time safety,
  I want the build to warn about enum variant values with no implementation,
  so that an unimplemented variant is fixed before release, not discovered in production.

  # Slice-07. US-6 all three scenarios; negative compilation tests are first-class.
  # REQUIRED fallback semantics untouched: still a compile error, never downgraded (D3).

  @pending @slice-07 @US-6 @kpi-6 @covers-R18 @contract-shape:unbounded-preservation
  Scenario: Missing enum implementation warned at compile time
    Given CheckoutFlow declares Variant enum CLASSIC, STREAMLINED, PREMIUM with NOOP fallback
    And only CLASSIC and STREAMLINED have variant implementations
    When Marco compiles the project
    Then compilation succeeds
    And a warning names CheckoutFlow.Variant.PREMIUM and lists the implemented values

  @pending @slice-07 @US-6 @covers-R19 @contract-shape:unbounded-preservation
  Scenario: Fully covered enum compiles silently
    Given all CheckoutFlow.Variant values have variant implementations
    When Marco compiles the project
    Then no flagzen warning is emitted

  @pending @slice-07 @US-6 @error @covers-R20 @contract-shape:unbounded-preservation
  Scenario: REQUIRED fallback semantics are unchanged
    Given CheckoutFlow uses FallbackStrategy.REQUIRED and PREMIUM has no implementation
    When Marco compiles the project
    Then compilation fails with the existing missing-variant error, not a warning
