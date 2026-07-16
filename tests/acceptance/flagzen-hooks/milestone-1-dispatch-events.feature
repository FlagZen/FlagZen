@feature-flagzen-hooks
Feature: Dispatch events carry every outcome, to every hook
  As a platform engineer,
  I want dispatch events to reach every registered hook and to distinguish fallback and unmatched outcomes,
  so that I can diagnose flag misbehavior instead of seeing only happy-path resolutions.

  # Slice-03. Outcome scenarios derive from the D1 taxonomy (RESOLVED is proven by the
  # walking skeleton): DEFAULT_VARIANT, NOOP_FALLBACK, UNMATCHED_VALUE, FLAG_MISSING.
  # Observational only: a hook receives the event with that outcome kind while the
  # dispatch behavior stays exactly as in v1.1.x (hooks observe, never influence).

  # Covers: US-1 "Every registered hook receives every dispatch event" (R2)

  @pending @slice-03 @US-1 @covers-R2 @contract-shape:bounded-change
  Scenario: Every registered hook receives every dispatch event
    Given Marco registered a counting hook and a logging hook
    When the application dispatches PaymentRetry once
    Then both hooks receive the same dispatch event
    And the hooks are invoked in registration order

  @pending @slice-03 @US-1 @covers-R1 @contract-shape:bounded-change
  Scenario: Default-variant fallback is visible to the operator
    Given Mei-Lin Chen registered a logging hook via the FlagZen configuration
    And a default variant "DefaultCheckout" is registered for "CheckoutFlow"
    And her flag provider returns "TURBO" for "checkout-flow"
    When her application dispatches a CheckoutFlow method call
    Then her hook receives one dispatch event with a default-variant outcome carrying the value "TURBO"
    And the default variant handles the call exactly as in v1.1.x

  @pending @slice-03 @US-1 @covers-R1 @contract-shape:bounded-change
  Scenario: No-op fallback is visible to the operator
    Given Mei-Lin Chen registered a logging hook via the FlagZen configuration
    And "DarkMode" uses fallback strategy NOOP
    And her flag provider returns "midnight" for "dark-mode"
    When her application dispatches a DarkMode method call
    Then her hook receives one dispatch event with a noop-fallback outcome
    And the method call does nothing, exactly as in v1.1.x

  @pending @slice-03 @US-1 @error @covers-R1 @contract-shape:bounded-change
  Scenario: Unmatched flag value is visible to the operator
    Given Mei-Lin Chen registered a logging hook via the FlagZen configuration
    And "CheckoutFlow" uses fallback strategy EXCEPTION
    And her flag provider returns "TURBO" for "checkout-flow"
    When her application dispatches a CheckoutFlow method call
    Then her hook receives one dispatch event with an unmatched-value outcome carrying the value "TURBO"
    And the caller still receives the unmatched variant error exactly as in v1.1.x

  @pending @slice-03 @US-1 @error @covers-R1 @contract-shape:bounded-change
  Scenario: Missing flag value is visible to the operator
    Given Mei-Lin Chen registered a logging hook via the FlagZen configuration
    And "CheckoutFlow" uses fallback strategy EXCEPTION
    And her flag provider has no value for "checkout-flow"
    When her application dispatches a CheckoutFlow method call
    Then her hook receives one dispatch event with a flag-missing outcome
    And the caller still receives the missing-flag error exactly as in v1.1.x
