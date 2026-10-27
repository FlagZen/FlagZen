Feature: Refusal of a contributed variant the feature cannot admit
  As an operator starting an application whose feature interfaces and variant
  implementations are compiled in different modules,
  I want a module that claims a variant value another module already claims, or
  a value the feature never declared, to stop startup and name the classes that
  disagree,
  so that a mis-assembled classpath is reported once, at startup, instead of
  surfacing later as a dispatch that silently reaches the wrong implementation
  or no implementation at all.

  @US-XM-04
  Scenario: Two modules claiming one variant value stop startup and name both contributors, whatever order the classpath is read in
    Given the feature "AdmissionCheckout" is published with flag key "admission-checkout" declaring the variant values "CLASSIC, STREAMLINED, PREMIUM"
    And the module "alpha" contributes the variant "StreamlinedByAlpha" for the declared value "STREAMLINED"
    And the module "beta" contributes the variant "StreamlinedByBeta" for the declared value "STREAMLINED"
    When the application starts with those modules on its classpath
    Then startup is refused before any feature proxy exists
    And the refusal names the variant value "STREAMLINED" of flag "admission-checkout"
    And the refusal names the contributing classes "StreamlinedByAlpha" and "StreamlinedByBeta"
    And the refusal tells the operator to remove one contribution or give it a distinct value
    When the application starts again with the contributing modules in the opposite classpath order
    Then startup is refused before any feature proxy exists
    And the refusal names the contributing classes "StreamlinedByAlpha" and "StreamlinedByBeta"
    And both refusals are the same message, byte for byte

  @US-XM-04
  Scenario: A contributed value the feature does not declare stops startup and names the contributor
    Given the feature "AdmissionCheckout" is published with flag key "admission-checkout" declaring the variant values "CLASSIC, STREAMLINED, PREMIUM"
    And an earlier edition of "AdmissionCheckout" also declared the variant value "LEGACY"
    And the module "legacy" contributes the variant "LegacyByModule" for the value "LEGACY" of the edition it was compiled against
    When the application starts with those modules on its classpath
    Then startup is refused before any feature proxy exists
    And the refusal names the variant value "LEGACY" of flag "admission-checkout"
    And the refusal names the contributing class "LegacyByModule"
    And the refusal reports "CLASSIC, STREAMLINED, PREMIUM" as the values the feature declares, in that order
    And the refusal tells the operator to declare the value or correct the contribution

  @US-XM-04
  Scenario: One startup refusal reports every admission problem this scenario assembled
    Given the feature "AdmissionCheckout" is published with flag key "admission-checkout" declaring the variant values "CLASSIC, STREAMLINED, PREMIUM"
    And the module "alpha" contributes the variant "StreamlinedByAlpha" for the declared value "STREAMLINED"
    And the module "beta" contributes the variant "StreamlinedByBeta" for the declared value "STREAMLINED"
    And an earlier edition of "AdmissionCheckout" also declared the variant value "LEGACY"
    And the module "legacy" contributes the variant "LegacyByModule" for the value "LEGACY" of the edition it was compiled against
    When the application starts with those modules on its classpath
    Then startup is refused before any feature proxy exists
    And the one refusal reports all 2 admission problems this scenario assembled
    And the refusal names the variant value "STREAMLINED" of flag "admission-checkout"
    And the refusal names the variant value "LEGACY" of flag "admission-checkout"
    # Both problems belong to one feature type, so the reported order is decided by
    # variant value: "LEGACY" precedes "STREAMLINED".
    And listed problem 1 concerns variant value "LEGACY" and names "LegacyByModule"
    And listed problem 2 concerns variant value "STREAMLINED" and names "StreamlinedByAlpha, StreamlinedByBeta"

  @US-XM-04
  Scenario: A correctly assembled classpath starts, and its refusal silence is not an unread classpath
    Given the feature "AdmissionCheckout" is published with flag key "admission-checkout" declaring the variant values "CLASSIC, STREAMLINED, PREMIUM"
    And the module "alpha" contributes the variant "StreamlinedByAlpha" for the declared value "STREAMLINED"
    When the application starts with those modules on its classpath
    Then startup completes and hands the application a dispatcher
    And the admitted variant "StreamlinedByAlpha" handles the call for flag value "STREAMLINED"
