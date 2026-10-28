Feature: Cross-module variant dispatch
  As a Java developer who publishes a feature interface in a library module
  and its variant implementations in other modules,
  I want the dispatcher to resolve a variant that was compiled in a different
  module than the feature it serves,
  so that a feature can be extended by a module its own module cannot see.

  @US-XM-01
  Scenario: A variant compiled in a different module handles the dispatch
    Given the feature "CrossModuleCheckout" is published by its own module with flag key "cross-module-checkout"
    And the variant "StreamlinedCrossModuleCheckout" for value "STREAMLINED" is compiled in a separate module
    And the cross-module flag provider returns "STREAMLINED" for "cross-module-checkout"
    When the developer resolves "CrossModuleCheckout" through the cross-module dispatcher
    Then the "StreamlinedCrossModuleCheckout" variant handles the cross-module call

  @US-XM-01
  Scenario: A declared value that no module implements is still refused, and the refusal names the contributed value
    Given the feature "CrossModuleCheckout" is published by its own module with flag key "cross-module-checkout"
    And the variant "StreamlinedCrossModuleCheckout" for value "STREAMLINED" is compiled in a separate module
    And the declared value "CLASSIC" is implemented by no module
    And the cross-module flag provider returns "CLASSIC" for "cross-module-checkout"
    When the developer resolves "CrossModuleCheckout" through the cross-module dispatcher
    Then the cross-module refusal reports "CLASSIC" as unmatched for "cross-module-checkout"
    And the cross-module refusal lists "STREAMLINED" among the known variants
