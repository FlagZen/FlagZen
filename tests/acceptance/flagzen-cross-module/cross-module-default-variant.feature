Feature: Cross-module default variant
  As a Java developer who publishes a feature interface in a library module and
  wants another module to decide what happens when no variant claims the flag
  value,
  I want a @DefaultVariant compiled in a different module to answer for that
  feature, and two modules each claiming to be its default to stop startup and
  name every contributor,
  so that the fallback can be supplied by the module that owns the decision,
  and a classpath where two modules disagree about it is reported once, at
  startup, instead of serving whichever default the classpath happened to be
  read in first.

  @US-XM-08
  Scenario: A default variant compiled in a different module answers a value no variant claims
    Given the feature "CrossModuleFallback" is published by its own module with flag key "cross-module-fallback" and no default of its own
    And the default variant "FallbackCrossModuleCheckout" for that feature is compiled in a separate module
    And the fallback flag provider returns "UNCLAIMED" for "cross-module-fallback"
    When the developer resolves "CrossModuleFallback" through the fallback dispatcher
    Then the contributed default "FallbackCrossModuleCheckout" handles the fallback call
    # The contributed default answers for ITS feature only: a default that leaked into
    # the catalog as a catch-all would make this unmatched value dispatch too, and the
    # positive observation above could not tell the two apart.
    And resolving "CrossModuleCheckout", which no module contributes a default for, with the unclaimed value "UNCLAIMED" is still refused

  @US-XM-08
  Scenario: Two modules claiming to be one feature's default stop startup and name both contributors, whatever order the classpath is read in
    Given the feature "SharedDefaultCheckout" is published with flag key "shared-default-checkout" by a module that owns no default
    # The two class names are chosen so that their SIMPLE-name order is the reverse of
    # their fully-qualified order: module "alpha" holds ZetaDefaultCheckout, module "zeta"
    # holds AlphaDefaultCheckout. A refusal sorted by simple name and one sorted by
    # qualified name therefore read differently here, so the ascending-order observation
    # below pins the sort key the design names, instead of passing under either.
    And the module "alpha" contributes the default variant "ZetaDefaultCheckout" for that feature
    And the module "zeta" contributes the default variant "AlphaDefaultCheckout" for that feature
    When the application starts with those default-contributing modules on its classpath
    Then startup is refused before any default is chosen
    And the default refusal names the feature "SharedDefaultCheckout"
    And the default refusal names the contributing default classes "ZetaDefaultCheckout" and "AlphaDefaultCheckout", in ascending order
    And the default refusal tells the operator that one feature can have only one default, and how to fix it
    When the application starts again with those default-contributing modules in the opposite classpath order
    Then startup is refused before any default is chosen
    And both default refusals are the same message, byte for byte

  @US-XM-08
  Scenario: Two default variants for one feature in a single compilation stop startup and name both, instead of one being picked silently
    # One javac run holds the @Feature interface AND both @DefaultVariant classes: this is
    # the exact shape measured to be resolved today by baking whichever default the
    # processor's unordered set yields first into that feature's own metadata, with exit 0
    # and no diagnostic. A dispute compiled against a SEPARATE api module would not reach
    # that code path at all, and so could not observe the declared behaviour change.
    Given the feature "SharedDefaultCheckout" is published with flag key "shared-default-checkout" together with two default variants "FirstDefaultCheckout" and "SecondDefaultCheckout" in one compilation
    When the application starts with that single module on its classpath
    Then startup is refused before any default is chosen
    And the default refusal names the feature "SharedDefaultCheckout"
    And the default refusal names the contributing default classes "FirstDefaultCheckout" and "SecondDefaultCheckout", in ascending order
    And the default refusal tells the operator that one feature can have only one default, and how to fix it

  @US-XM-08
  Scenario: One module claiming to be a feature's default starts, and its refusal silence is not an unread classpath
    Given the feature "SharedDefaultCheckout" is published with flag key "shared-default-checkout" by a module that owns no default
    And the module "alpha" contributes the default variant "AlphaDefaultCheckout" for that feature
    When the application starts with those default-contributing modules on its classpath
    Then startup completes and hands the application a dispatcher for the contributed default
    And the contributed default "AlphaDefaultCheckout" answers the unclaimed value "UNCLAIMED" of flag "shared-default-checkout"

  @US-XM-08
  Scenario: A feature whose own module holds its default keeps that default, and is not refused as a dispute with itself
    Given the feature "LocalDefaultCheckout" is published with flag key "local-default-checkout" together with its own default variant "OwnDefaultCheckout" in one module
    When the application starts with that single module on its classpath
    Then startup completes and hands the application a dispatcher for the contributed default
    And the contributed default "OwnDefaultCheckout" answers the unclaimed value "UNCLAIMED" of flag "local-default-checkout"

  @US-XM-08
  Scenario: A feature's own default and another module's default for it stop startup and name both, instead of one quietly winning
    # The third and last shape a default dispute can take, and the only one in which the
    # two claimants are not peers: the feature's OWN module baked a default into its
    # metadata, and a module it cannot see contributes a differently named one. The
    # preceding scenario proves the feature's own default is not a dispute with itself, so
    # only this scenario can tell "the own default and a contributed one are merged by
    # name" apart from "a contributed default silently displaces, or is displaced by, the
    # feature's own".
    Given the feature "OwnedDefaultCheckout" is published with flag key "owned-default-checkout" together with its own default variant "ZetaOwnedDefaultCheckout" in one module
    # Simple-name order is again the reverse of fully-qualified order: the feature's own
    # module holds ZetaOwnedDefaultCheckout, module "zeta" holds AlphaOwnedDefaultCheckout.
    And the module "zeta" contributes the default variant "AlphaOwnedDefaultCheckout" for that feature
    When the application starts with those default-contributing modules on its classpath
    Then startup is refused before any default is chosen
    And the default refusal names the feature "OwnedDefaultCheckout"
    And the default refusal names the contributing default classes "ZetaOwnedDefaultCheckout" and "AlphaOwnedDefaultCheckout", in ascending order
    And the default refusal tells the operator that one feature can have only one default, and how to fix it
