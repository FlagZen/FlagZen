@feature-flagzen-hooks
Feature: Hotspots ranked by dispatch volume
  As a Java developer prioritizing flag cleanup and review,
  I want features ranked by actual dispatch volume with per-variant distribution,
  so that attention goes where traffic goes, not where someone shouts loudest.

  # Slice-06. US-5 all three scenarios. The ranking derives from the same usage
  # snapshot the developer can query directly -- one source of truth (usage_snapshot).

  @slice-06 @US-5 @kpi-4 @covers-R15 @contract-shape:pure-function
  Scenario: Features ranked by dispatch volume
    Given "checkout-flow" has 1200, "payment-retry" 800, and "dark-mode" 40 dispatches
    When Marco requests the hotspot ranking
    Then the features appear in that order with their dispatch counts

  @slice-06 @US-5 @covers-R16 @contract-shape:pure-function
  Scenario: Variant distribution visible inside a hotspot
    Given "checkout-flow" dispatched 1080 times to STREAMLINED and 120 times to CLASSIC
    When Marco inspects the "checkout-flow" hotspot entry
    Then he sees the per-variant distribution

  @slice-06 @US-5 @covers-R17 @contract-shape:pure-function
  Scenario: Ranking agrees with the usage snapshot
    Given a usage snapshot has been collected
    When Marco compares the hotspot ranking against the snapshot
    Then every count in the ranking equals the corresponding snapshot count

  # Feature-end AT audit pins (2026-07-17): ranking volume is the outcome-bucket total
  # (D5/ADR-028) -- traffic is traffic, resolved or fallback, so a misbehaving hot flag
  # cannot hide below a quieter healthy one; and an empty window ranks nothing, not an error.

  @slice-06 @US-5 @covers-R15 @contract-shape:pure-function
  Scenario: Hotspot volume counts every outcome kind
    Given "DarkMode" uses fallback strategy NOOP
    And "dark-mode" resolved 30 dispatches to ENABLED and fell back on 70 more
    And "payment-retry" has 60 cleanly resolved dispatches
    When Marco requests the hotspot ranking
    Then "dark-mode" outranks "payment-retry" with a volume of 100

  @slice-06 @US-5 @error @covers-R15 @contract-shape:pure-function
  Scenario: Ranking before any traffic is empty, not an error
    Given the statistics collector is registered and no dispatch has occurred
    When Marco requests the hotspot ranking
    Then the ranking has no entries
    And no error is raised
