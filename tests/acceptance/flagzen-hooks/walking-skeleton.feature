@feature-flagzen-hooks @walking-skeleton
Feature: Flag dispatch observable through one registered hook
  As a platform engineer running FlagZen-based services,
  I want every flag dispatch to emit an event to a hook I register,
  so that I can see which variant serves traffic in my own tooling.

  # Walking skeleton (slice-01, D2): SPI in core -> generated proxy emits one event ->
  # in-memory hook registered via FlagZen.dispatcher(...) -> operator observes the event.
  # Covers: US-1 "Operator sees which variant served a request" (R1)

  @slice-01 @US-1 @covers-R1 @kpi-1 @contract-shape:bounded-change
  Scenario: Operator sees which variant served a request
    Given Mei-Lin Chen registered a logging hook via the FlagZen configuration
    And her flag provider returns "STREAMLINED" for "checkout-flow"
    When her application dispatches a CheckoutFlow method call
    Then her hook receives one dispatch event naming feature "checkout-flow" and variant "STREAMLINED"
    And the dispatched call returns the StreamlinedCheckout behavior unchanged

  # Covers: US-1 "Registration takes minimal code" (R3, KPI-1)

  @slice-01 @US-1 @covers-R3 @kpi-1 @contract-shape:bounded-change
  Scenario: Registration takes minimal code
    Given Mei-Lin has a working FlagZen application
    When she adds hook registration to her FlagZen configuration
    Then the hook registration change is at most 3 lines
    And no provider-specific instrumentation is added anywhere

  # Covers: US-1 "Dispatch without hooks is unchanged" (R4; behavioral leg of KPI-2/R22 --
  # the statistical leg is the JMH parity gate in DELIVER, ADR-030)

  @slice-01 @US-1 @covers-R4 @covers-R22 @kpi-2 @contract-shape:bounded-change
  Scenario: Dispatch without hooks is unchanged
    Given a service with no hooks registered
    When it dispatches "dark-mode" with provider value "on"
    Then the resolved behavior, fallback semantics, and exceptions are identical to v1.1.x

  # Induced sad path: D6 declares registration null-hostile; journey step-1 failure mode
  # "Null hook registered -- must fail fast at configuration time, not at dispatch time" (R21)

  @slice-01 @US-1 @error @covers-R21 @contract-shape:bounded-change
  Scenario: Null hook is rejected when the application is configured
    Given Mei-Lin has a working FlagZen application
    When she registers a null hook in the FlagZen configuration
    Then the configuration is rejected before any dispatch occurs
