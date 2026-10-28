@feature-flagzen-hooks
Feature: Dead flags surfaced for safe removal
  As a Java developer with months-old flag conditionals,
  I want removal candidates backed by an explicit observation window,
  so that I delete stale flags on evidence instead of courage.

  # Slice-05. US-4 all three scenarios. The compiled inventory side comes from the
  # existing generated FeatureMetadata ServiceLoader registry; the report is
  # evidence with an explicit window, never a verdict.

  @slice-05 @US-4 @kpi-5 @covers-R12 @covers-R14 @contract-shape:pure-function
  Scenario: Never-dispatched flag listed as a removal candidate
    Given "legacy-invoice-format" is a compiled feature in Marco's service
    And it has zero observed dispatches since the observation window began
    When Marco requests the dead-flag report
    Then "legacy-invoice-format" is listed as a removal candidate
    And the report states the observation window start

  @slice-05 @US-4 @covers-R13 @contract-shape:pure-function
  Scenario: Active flags never appear in the report
    Given "checkout-flow" was dispatched during the observation window
    When Marco requests the dead-flag report
    Then "checkout-flow" is not listed

  @slice-05 @US-4 @covers-R14 @contract-shape:pure-function
  Scenario: Seasonal flag is judged, not auto-condemned
    Given "year-end-statements" has zero dispatches in a 32-day July window
    When Marco reads the dead-flag report
    Then the entry shows the exact window so he can defer deletion of a seasonal flag

  # Feature-end AT audit pins (2026-07-17): D5/ADR-028 outcome-bucket semantics -- any
  # observed dispatch marks a flag alive, whatever its outcome (its call sites still
  # run); and the pre-traffic report is evidence with a window, never a crash.

  @slice-05 @US-4 @covers-R13 @contract-shape:pure-function
  Scenario: A flag serving only fallbacks is alive, not dead
    Given "DarkMode" uses fallback strategy NOOP
    And the window's only "dark-mode" traffic is 5 dispatches that all fell back with a no-op
    When Marco requests the dead-flag report
    Then "dark-mode" is not listed

  @slice-05 @US-4 @error @covers-R12 @covers-R14 @contract-shape:pure-function
  Scenario: Report requested before any traffic is evidence, not a crash
    Given the statistics collector is registered and no dispatch has occurred
    When Marco requests the dead-flag report
    Then every compiled feature is listed as a removal candidate
    And the report states the observation window start
    And no error is raised
