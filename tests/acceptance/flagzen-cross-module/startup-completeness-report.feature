Feature: Startup report of declared variant values no module implements
  As an operator starting an application whose feature interfaces and variant
  implementations are compiled in different modules,
  I want a declared variant value that no module on the classpath implements to
  be reported while the catalog is built,
  so that I learn about the gap once, before the application serves anything,
  instead of meeting it later as a dispatch that fails for whoever happens to
  set that flag value first.

  @US-XM-05
  Scenario: A declared value no module implements is reported at startup, naming the gap and what the catalog did find
    Given the classpath carries the feature "CrossModuleCheckout" with flag key "cross-module-checkout" declaring 3 variant values
    And only the variant value "STREAMLINED" of "cross-module-checkout" is implemented by a module on that classpath
    When the application starts and its startup report is collected before any dispatch
    Then exactly 1 completeness report is logged for the whole catalog build
    And metadata that reports no declared variant values at all is skipped without a record
    And the features "same-package-checkout, foreign-package-checkout", which a module does implement completely, are not reported either
    And the report for "cross-module-checkout" names the feature "com.flagzen.acceptance.crossmodule.api.CrossModuleCheckout"
    And the report for "cross-module-checkout" names "CLASSIC, PREMIUM" as the declared values no module implements
    And the report for "cross-module-checkout" reports "implemented: STREAMLINED" as what the assembled catalog did find
    And the reported missing and implemented values together account for all 3 values the feature declares
    And the report for "cross-module-checkout" tells the operator how to close the gap
    And the report is a warning and startup still hands the application a dispatcher
    And dispatching the unimplemented value "CLASSIC" still fails with the unchanged unmatched-variant refusal
    And that dispatch added no further completeness report, leaving 1 for the one catalog build

  @US-XM-05
  Scenario: The report lists the unimplemented values in the order the feature declares them
    Given a published feature module declares the variant values "PREMIUM, CLASSIC, STREAMLINED" for flag key "ordered-checkout" in that order
    And the module "ordered" implements the variant value "STREAMLINED" of "ordered-checkout"
    When the application starts over those modules and its startup report is collected before any dispatch
    Then the report for "ordered-checkout" names "PREMIUM, CLASSIC" as the declared values no module implements
    And the report for "ordered-checkout" lists those values in the feature's declaration order

  @US-XM-05
  Scenario: A feature that two modules between them complete is not reported, and that silence is not an unread catalog
    Given a published feature module declares the variant values "CLASSIC, STREAMLINED" for flag key "complete-checkout" in that order
    And the module "alpha" implements the variant value "CLASSIC" of "complete-checkout"
    And the module "beta" implements the variant value "STREAMLINED" of "complete-checkout"
    When the application starts over those modules and its startup report is collected before any dispatch
    Then no completeness report is logged for "complete-checkout"
    And the same startup did report the incomplete feature "cross-module-checkout"
    And the contributed variant value "STREAMLINED" of "complete-checkout" still handles its call

  @US-XM-05
  Scenario: A feature that falls back to a default variant is not reported, and that silence is not an unread catalog
    Given a published feature module declares the variant values "CLASSIC, STREAMLINED" for flag key "defaulted-checkout" in that order
    And that feature module ships "STREAMLINED" as its own default variant, leaving "CLASSIC" to no module
    When the application starts over those modules and its startup report is collected before any dispatch
    Then no completeness report is logged for "defaulted-checkout"
    And the same startup did report the incomplete feature "cross-module-checkout"
