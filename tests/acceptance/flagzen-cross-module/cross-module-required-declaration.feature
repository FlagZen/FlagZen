Feature: A REQUIRED feature declared cross-module compiles, and startup holds it to its promise
  As a Java developer who publishes a REQUIRED feature interface in a library module
  and implements its variants in other modules,
  I want to declare that the implementations arrive from elsewhere,
  so that my own module compiles at all, and the totality REQUIRED promises is still
  checked -- once, before the application serves anything -- instead of being quietly
  dropped the moment the implementations moved out of my compilation.

  @US-XM-09
  Scenario: The feature's own module compiles once the author declares it cross-module on the interface
    Given a REQUIRED feature "PlanTier" with flag key "plan-tier" declaring the variant values "BASIC, PREMIUM"
    And no module in that compilation implements any of those values
    And the author declares the feature cross-module on the interface itself
    When that module is compiled
    Then the module compiles
    And it generated the feature's metadata and registered it for startup discovery
    And the compiler warns that "plan-tier" still owes "BASIC, PREMIUM" and defers the check to startup
    And the compiler does not warn that any of those values is an unused variant
    And the identical source without that declaration is still refused at compile time, naming "BASIC, PREMIUM"
    And a second REQUIRED feature "BillingTier" compiled alongside it, declaring nothing, is still refused naming "BASIC, PREMIUM"

  @US-XM-09
  Scenario: A build that is cross-module throughout declares it once for the whole compilation
    Given a REQUIRED feature "PlanTier" with flag key "plan-tier" declaring the variant values "BASIC, PREMIUM"
    And no module in that compilation implements any of those values
    And the build declares the whole compilation cross-module
    When that module is compiled
    Then the module compiles
    And it generated the feature's metadata and registered it for startup discovery
    And the compiler warns that "plan-tier" still owes "BASIC, PREMIUM" and defers the check to startup
    And the compiler does not report that declaration as something no processor understood

  @US-XM-09
  Scenario: Startup refuses a REQUIRED cross-module feature whose declared value no module implements
    Given a published module declares the REQUIRED feature "required-checkout" cross-module, with the variant values "PREMIUM, CLASSIC, STREAMLINED" in that order
    And a published module declares the non-REQUIRED feature "lenient-checkout" cross-module, with the variant values "PREMIUM, CLASSIC, STREAMLINED" in that order
    And the module "alpha" contributes the variant value "STREAMLINED" of "required-checkout"
    And the module "alpha" contributes the variant value "STREAMLINED" of "lenient-checkout"
    When the application starts over those published modules
    Then startup is refused before any feature proxy is handed out
    And the refusal names the flag key "required-checkout" and its feature interface
    And the refusal names "PREMIUM, CLASSIC" as the declared values no module implements
    And the refusal lists those values in the feature's declaration order
    And the refusal reports "implemented: STREAMLINED" as what the assembled catalog did find
    And the reported missing and implemented values together account for all 3 values "required-checkout" declares
    And the refusal tells the operator how to close the gap
    And the refusal says nothing about "lenient-checkout", whose identical gap promises no totality

  @US-XM-09
  Scenario: Startup admits a REQUIRED cross-module feature that two modules complete between them
    Given a published module declares the REQUIRED feature "complete-required-checkout" cross-module, with the variant values "PREMIUM, CLASSIC" in that order
    And the module "alpha" contributes the variant value "PREMIUM" of "complete-required-checkout"
    And the module "beta" contributes the variant value "CLASSIC" of "complete-required-checkout"
    When the application starts over those published modules
    Then startup completes and hands the application a working dispatcher
    And the contributed variant value "CLASSIC" of "complete-required-checkout" handles its call

  @US-XM-09
  Scenario: Startup admits a REQUIRED cross-module feature whose own default answers for the gap
    Given a published module declares the REQUIRED feature "defaulted-required-checkout" cross-module, with the variant values "PREMIUM, CLASSIC" in that order
    And that module ships "PREMIUM" as the feature's own default variant, leaving "CLASSIC" to no module
    When the application starts over those published modules
    Then startup completes and hands the application a working dispatcher
    And the unimplemented value "CLASSIC" of "defaulted-required-checkout" is served by the feature's own default
