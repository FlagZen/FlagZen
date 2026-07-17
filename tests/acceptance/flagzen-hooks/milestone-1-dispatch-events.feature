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

  @slice-03 @US-1 @covers-R2 @contract-shape:bounded-change
  Scenario: Every registered hook receives every dispatch event
    Given Marco registered a counting hook and a logging hook
    When the application dispatches PaymentRetry once
    Then both hooks receive the same dispatch event
    And the hooks are invoked in registration order

  @slice-03 @US-1 @covers-R1 @contract-shape:bounded-change
  Scenario: Default-variant fallback is visible to the operator
    Given Mei-Lin Chen registered a logging hook via the FlagZen configuration
    And a default variant "DefaultCheckout" is registered for "CheckoutFlow"
    And her flag provider returns "TURBO" for "checkout-flow"
    When her application dispatches a CheckoutFlow method call
    Then her hook receives one dispatch event with a default-variant outcome carrying the value "TURBO"
    And the default variant handles the call exactly as in v1.1.x

  @slice-03 @US-1 @covers-R1 @contract-shape:bounded-change
  Scenario: No-op fallback is visible to the operator
    Given Mei-Lin Chen registered a logging hook via the FlagZen configuration
    And "DarkMode" uses fallback strategy NOOP
    And her flag provider returns "midnight" for "dark-mode"
    When her application dispatches a DarkMode method call
    Then her hook receives one dispatch event with a noop-fallback outcome
    And the method call does nothing, exactly as in v1.1.x

  @slice-03 @US-1 @error @covers-R1 @contract-shape:bounded-change
  Scenario: Unmatched flag value is visible to the operator
    Given Mei-Lin Chen registered a logging hook via the FlagZen configuration
    And "CheckoutFlow" uses fallback strategy EXCEPTION
    And her flag provider returns "TURBO" for "checkout-flow"
    When her application dispatches a CheckoutFlow method call
    Then her hook receives one dispatch event with an unmatched-value outcome carrying the value "TURBO"
    And the caller still receives the unmatched variant error exactly as in v1.1.x

  @slice-03 @US-1 @error @covers-R1 @contract-shape:bounded-change
  Scenario: Missing flag value is visible to the operator
    Given Mei-Lin Chen registered a logging hook via the FlagZen configuration
    And "CheckoutFlow" uses fallback strategy EXCEPTION
    And her flag provider has no value for "checkout-flow"
    When her application dispatches a CheckoutFlow method call
    Then her hook receives one dispatch event with a flag-missing outcome
    And the caller still receives the missing-flag error exactly as in v1.1.x

  # Covers: US-1 emission through a TYPED (INT) proxy shape (R1). ADR-024 promises every
  # generated proxy emits, yet only the map-based STRING proxy shape was AT-covered
  # (slice-01 AT gap, session decision D5). Narrowed to plain INT: the acceptance
  # fixtures have no typed feature with condition-ordered variants (@Condition is
  # exercised only in flagzen-examples), so condition-ordered emission stays uncovered.

  @slice-03 @US-1 @covers-R1 @contract-shape:bounded-change
  Scenario: Integer-typed dispatch is visible to the operator
    Given Marco registered a counting hook via the FlagZen configuration
    And his flag provider returns integer 10 for "max-retries"
    When his application dispatches a RetryStrategy method call
    Then his hook receives one dispatch event naming feature "max-retries" and variant "10"
    And the AggressiveRetry variant handles the call exactly as in v1.1.x
