@feature-flagzen-hooks
Feature: Flag usage known on demand
  As a Java developer owning a flag inventory,
  I want per-feature and per-variant dispatch counts with last-seen times, queryable on demand,
  so that my quarterly flag audit runs on counts instead of grep and folklore.

  # Slice-04. US-3 all three scenarios, including the @property exact-counts
  # invariant (8 threads x 1000 dispatches = exactly 8000).

  @slice-04 @US-3 @kpi-4 @covers-R9 @contract-shape:pure-function
  Scenario: Developer reads per-variant usage on demand
    Given Marco's service dispatched "checkout-flow" 1080 times to STREAMLINED and 120 times to CLASSIC
    When he queries the usage snapshot
    Then he sees both per-variant counts and the last-dispatched timestamp for "checkout-flow"
    And the snapshot states when the observation window began

  @slice-04 @US-3 @covers-R10 @contract-shape:pure-function
  Scenario: Empty snapshot before traffic is a valid answer
    Given the statistics collector is registered and no dispatch has occurred
    When Marco queries the usage snapshot
    Then he receives an empty snapshot with the window start
    And no error is raised

  @slice-04 @US-3 @property @covers-R11 @contract-shape:pure-function
  Scenario: Counts are exact under concurrent dispatch
    Given 8 threads each dispatch "payment-retry" 1000 times concurrently
    When the usage snapshot is queried after all threads complete
    Then the total count for "payment-retry" is exactly 8000

  # Feature-end AT audit pin (2026-07-17): D5/ADR-028 outcome buckets -- the snapshot
  # counts every dispatch outcome, not only clean resolutions (total = sum over buckets).
  # Production behavior exists and is unit-tested; this pins it at the acceptance surface.

  @slice-04 @US-3 @covers-R9 @contract-shape:pure-function
  Scenario: Statistics count every dispatch outcome, not only clean resolutions
    Given "DarkMode" uses fallback strategy NOOP
    And Marco's service resolved "dark-mode" 6 times to ENABLED
    And 4 more "dark-mode" dispatches served the unmatched value "midnight" and fell back
    When Marco queries the usage snapshot
    Then the "dark-mode" entry shows 6 resolved and 4 noop-fallback dispatches
    And the total count for "dark-mode" is exactly 10
