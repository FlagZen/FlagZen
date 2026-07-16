@feature-flagzen-hooks
Feature: Application safe from broken hooks
  As a platform engineer gatekeeping shared production paths,
  I want a hook that throws to never break, delay, or alter dispatch,
  so that I can approve dispatch instrumentation for production with provably zero blast radius.

  # Slice-02. US-2 all four scenarios, including the @property isolation invariant (KPI-3).
  # Hook failures surface with hook identity outside the dispatch call path (D7:
  # observable in acceptance tests via a custom failure handler).

  @pending @slice-02 @US-2 @error @kpi-3 @covers-R5 @contract-shape:bounded-change
  Scenario: A throwing hook never breaks dispatch
    Given Mei-Lin registered a hook that throws NullPointerException on every event
    And her flag provider returns "STREAMLINED" for "checkout-flow"
    When her application dispatches a CheckoutFlow method call
    Then the call returns the StreamlinedCheckout behavior
    And the caller observes no exception from the hook

  @pending @slice-02 @US-2 @error @covers-R6 @contract-shape:bounded-change
  Scenario: One broken hook does not silence the others
    Given a throwing hook and a healthy counting hook are both registered
    When the application dispatches CheckoutFlow 10 times
    Then the counting hook has received all 10 events

  @pending @slice-02 @US-2 @error @covers-R7 @contract-shape:bounded-change
  Scenario: Hook failures are visible to the operator
    Given Mei-Lin registered a hook that throws on every event
    When her application dispatches a CheckoutFlow method call
    Then the failure is surfaced with the hook's identity and the thrown exception
    And it is surfaced outside the dispatch call path

  @pending @slice-02 @US-2 @property @kpi-3 @covers-R8 @contract-shape:bounded-change
  Scenario: Dispatch correctness is independent of hook behavior
    Given any combination of registered hooks including throwing, slow, and healthy hooks
    When every feature is dispatched under each hook combination
    Then every dispatch resolves to exactly the variant it would resolve to with no hooks registered
