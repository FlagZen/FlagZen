Feature: Refusal of a cross-module variant a condition-ordered feature can never evaluate
  As an operator starting an application whose feature interfaces and variant
  implementations are compiled in different modules,
  I want a variant that a condition- or order-based feature can never evaluate to
  stop startup and name the class that contributes it,
  so that a variant written in good faith is reported as unreachable at startup,
  instead of being accepted in silence and surfacing much later as a dispatch that
  blames the flag value and names neither the module nor the limitation.

  @US-XM-06
  Scenario: A variant contributed to a condition-ordered feature stops startup and names the contributor
    Given the feature "OrderedCrossModuleCheckout" with flag key "ordered-cross-module-checkout" chooses between its variants by order
    And the module "ordered-contributor" contributes the variant "StreamlinedOrderedCrossModuleCheckout" for the value "STREAMLINED" of that feature
    When the application starts with those modules and asks for the value "STREAMLINED" of flag "ordered-cross-module-checkout"
    Then the application refuses to start and dispatches nothing
    And the refusal names the unevaluable contributing class "com.flagzen.acceptance.crossmodule.ordered.impl.StreamlinedOrderedCrossModuleCheckout"
    And the refusal names the feature "OrderedCrossModuleCheckout", its flag "ordered-cross-module-checkout" and the value "STREAMLINED"
    And the refusal states why with the words "can never be evaluated"
    And the refusal tells the operator how with the words "the module that owns"
    # The discriminator against the behaviour this value replaces: today the
    # contribution is accepted in silence and the operator meets an unmatched-variant
    # error that blames the flag value and names no module.
    And the refusal is not the unmatched-variant error that names no module

  @US-XM-06
  Scenario: A cross-module variant declaring its own dispatch order stops startup, even when the feature it targets has none
    Given the feature "CrossModuleCheckout" with flag key "cross-module-checkout" chooses between its variants by value alone
    And the module "conditioned-contributor" contributes the variant "PremiumConditionedCrossModuleCheckout" for the value "PREMIUM" declaring its own dispatch order
    When the application starts with those modules and asks for the value "PREMIUM" of flag "cross-module-checkout"
    Then the application refuses to start and dispatches nothing
    And the refusal names the unevaluable contributing class "com.flagzen.acceptance.crossmodule.conditioned.impl.PremiumConditionedCrossModuleCheckout"
    And the refusal names the feature "CrossModuleCheckout", its flag "cross-module-checkout" and the value "PREMIUM"
    And the refusal states why with the words "can never be evaluated"
    And the refusal tells the operator how with the words "remove the order"
    And the refusal is not the unmatched-variant error that names no module

  @US-XM-06
  Scenario: One startup refusal reports every unevaluable contribution this classpath carries, in a classpath-independent order
    Given the feature "OrderedCrossModuleCheckout" with flag key "ordered-cross-module-checkout" chooses between its variants by order
    And the feature "CrossModuleCheckout" with flag key "cross-module-checkout" chooses between its variants by value alone
    And the module "ordered-contributor" contributes the variant "StreamlinedOrderedCrossModuleCheckout" for the value "STREAMLINED" of that feature
    And the module "conditioned-contributor" contributes the variant "PremiumConditionedCrossModuleCheckout" for the value "PREMIUM" declaring its own dispatch order
    When the application starts with those modules and asks for the value "STREAMLINED" of flag "ordered-cross-module-checkout"
    Then the application refuses to start and dispatches nothing
    And the one refusal reports all 2 unevaluable contributions this scenario assembled
    # Ordered by feature type name, then by contributing class name, so the operator
    # reads the same message whatever order the classpath was assembled in.
    And listed unevaluable contribution 1 names "com.flagzen.acceptance.crossmodule.conditioned.impl.PremiumConditionedCrossModuleCheckout"
    And listed unevaluable contribution 2 names "com.flagzen.acceptance.crossmodule.ordered.impl.StreamlinedOrderedCrossModuleCheckout"
    When the application starts again with those modules in the opposite order on its classpath
    Then the application refuses to start and dispatches nothing
    And both startups refuse with the same message, byte for byte

  @US-XM-06
  Scenario: An ordered variant living in its own feature's module keeps dispatching, and is never refused
    Given the feature "OrderedCrossModuleCheckout" with flag key "ordered-cross-module-checkout" chooses between its variants by order
    And no module contributes a variant that feature cannot evaluate
    When the developer resolves "OrderedCrossModuleCheckout" with the flag set to "CLASSIC"
    Then startup completes and the "ClassicOrderedCrossModuleCheckout" variant handles the call
