@feature-flagzen-hooks
Feature: Hotspots ranked by dispatch volume
  As a Java developer prioritizing flag cleanup and review,
  I want features ranked by actual dispatch volume with per-variant distribution,
  so that attention goes where traffic goes, not where someone shouts loudest.

  # Slice-06. US-5 all three scenarios. The ranking derives from the same usage
  # snapshot the developer can query directly -- one source of truth (usage_snapshot).

  @pending @slice-06 @US-5 @kpi-4 @covers-R15 @contract-shape:pure-function
  Scenario: Features ranked by dispatch volume
    Given "checkout-flow" has 1200, "payment-retry" 800, and "dark-mode" 40 dispatches
    When Marco requests the hotspot ranking
    Then the features appear in that order with their dispatch counts

  @pending @slice-06 @US-5 @covers-R16 @contract-shape:pure-function
  Scenario: Variant distribution visible inside a hotspot
    Given "checkout-flow" dispatched 1080 times to STREAMLINED and 120 times to CLASSIC
    When Marco inspects the "checkout-flow" hotspot entry
    Then he sees the per-variant distribution

  @pending @slice-06 @US-5 @covers-R17 @contract-shape:pure-function
  Scenario: Ranking agrees with the usage snapshot
    Given a usage snapshot has been collected
    When Marco compares the hotspot ranking against the snapshot
    Then every count in the ranking equals the corresponding snapshot count
