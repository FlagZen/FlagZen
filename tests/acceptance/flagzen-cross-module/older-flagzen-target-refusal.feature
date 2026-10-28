Feature: Refusal of a contributed variant whose target module is too old to be checked
  As an operator upgrading a multi-module application to the FlagZen that lets a variant
  live in a different module than its feature,
  I want a contribution aimed at a feature whose own module I have not yet recompiled to
  stop startup, naming the feature and the contributing class,
  so that a half-finished upgrade is reported once, before anything is served, instead of
  merging a contribution that none of the cross-module checks could look at -- which on a
  condition-ordered feature means silently ignoring it.

  @US-XM-10
  Scenario: A contribution to a feature compiled by an older FlagZen stops startup and names the feature and the contributor
    Given a feature "LegacyCheckout" with flag key "legacy-checkout" is published by a module compiled by an older FlagZen
    And that module's metadata reports version 2, older than the version 3 the cross-module checks read
    And the module "legacyimpl" contributes the variant "StreamlinedLegacyCheckout" for the value "STREAMLINED" of "legacy-checkout"
    When the application starts over those modules
    Then startup is refused before the application is handed a feature proxy
    And the refusal names the flag key "legacy-checkout" and the feature interface "com.flagzen.acceptance.crossmodule.legacy.LegacyCheckout"
    And the refusal names the contributing class "StreamlinedLegacyCheckout" from the other module
    And the refusal reports that the target's metadata is version 2
    And the refusal says the target can report neither its declared variant values nor its value type
    And the refusal says merging the contribution would accept it with none of the cross-module checks
    And the refusal warns that such a contribution would be silently ignored on a condition-ordered feature
    And the refusal tells the operator to recompile the module owning the feature

  @US-XM-10
  Scenario: Two modules contributing to one feature compiled by an older FlagZen are refused together, in sorted order, whatever order the classpath is read in
    Given a feature "LegacyCheckout" with flag key "legacy-checkout" is published by a module compiled by an older FlagZen
    And that module's metadata reports version 2, older than the version 3 the cross-module checks read
    And the module "zeta" contributes the variant "ZetaLegacyCheckout" for the value "ZETA" of "legacy-checkout"
    And the module "alpha" contributes the variant "AlphaLegacyCheckout" for the value "ALPHA" of "legacy-checkout"
    When the application starts over those modules
    Then startup is refused before the application is handed a feature proxy
    And one single refusal accounts for both contributions rather than stopping at the first
    And the refusal names "AlphaLegacyCheckout" before "ZetaLegacyCheckout", sorted, opposite to the order the classpath carries them
    And starting again with the contributing modules in the opposite classpath order is refused with a byte-identical message

  @US-XM-10
  Scenario: A feature compiled by an older FlagZen keeps serving its own variant when no module contributes to it
    Given a feature "LegacyCheckout" with flag key "legacy-checkout" is published by a module compiled by an older FlagZen
    And that module's metadata reports version 2, older than the version 3 the cross-module checks read
    And no module contributes a variant of "legacy-checkout"
    When the application starts over those modules
    Then startup completes and the application is handed a working dispatcher
    And the published module's own variant answers "classic" for flag value "CLASSIC"
