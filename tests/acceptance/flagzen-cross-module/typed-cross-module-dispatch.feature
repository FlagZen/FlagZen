Feature: Typed cross-module variant dispatch
  As a Java developer who publishes an int-, long-, boolean- or double-valued
  feature interface in a library module and its variant implementations in other
  modules,
  I want a typed feature to reach a variant compiled elsewhere exactly as a
  string-valued one does, and a contributed key the declared type cannot hold to
  stop startup and name it,
  so that typing a feature neither costs me cross-module extension nor turns a
  stale contributing module into a parse crash from inside generated code or a
  silently wrong binding.

  # The guards below are the typed half of the path behavior 1 opened. They are
  # expected to pass already: a variant that declares intValue, longValue,
  # booleanValue or doubleValue for a feature compiled elsewhere is announced by
  # the same contribution mechanism, and the merged string-keyed map is converted
  # into the typed map inside the feature's own generated proxy factory. They stay
  # in this oracle because the canonical-key rule this behavior adds runs between
  # those two steps, and nothing else in the suite would notice it breaking them.
  @US-XM-07
  Scenario Outline: A variant compiled in a different module handles the <type> typed dispatch
    Given the <type> feature "<feature>" is published by its own module with flag key "<flag>"
    And the variant "<variant>" for <type> value "<value>" is compiled in a separate module
    And the typed flag provider returns "<value>" for "<flag>"
    When the developer resolves the <type> feature "<feature>" through the cross-module dispatcher
    Then the "<variant>" variant handles the typed cross-module call

    # The DOUBLE row dispatches on an exact match of the canonical key, which is the
    # measured behaviour of the map-based proxy: a @CloseTo delta is honoured only on
    # the ordered path, and a contributed variant carries no order. 0.25 round-trips
    # exactly through String.valueOf and Double.parseDouble, so the key itself can
    # never be the cause of a miss.
    Examples: Typed features extended from another module
      | type    | feature             | flag                   | variant           | value |
      | INT     | CrossModuleRetries  | cross-module-retries   | AggressiveRetries | 5     |
      | LONG    | CrossModuleQuota    | cross-module-quota     | LargeQuota        | 50000 |
      | BOOLEAN | CrossModuleBetaGate | cross-module-beta-gate | BetaEnabled       | true  |
      | DOUBLE  | CrossModuleDiscount | cross-module-discount  | PremiumDiscount   | 0.25  |

  @US-XM-07
  Scenario: A boolean variant written with the when-true and when-false sugar is reachable from another module
    Given the BOOLEAN feature "SugarGate" is published by its own module with flag key "sugar-gate"
    And the module "sugar" contributes the variant "SugarOn" for the true case using the when-true sugar
    And the module "sugar" contributes the variant "SugarOff" for the false case using the when-false sugar
    When the typed application starts over those modules and the flag reads "true"
    Then the "SugarOn" variant handles the typed cross-module call
    When the typed application starts over those modules and the flag reads "false"
    Then the "SugarOff" variant handles the typed cross-module call

  # The three refusals below are reached the way an operator reaches them: a module
  # compiled against an earlier edition of the feature, where the flag was still
  # string-valued, left on the classpath after the feature was typed. Its generated
  # contribution then carries a key the declared type cannot hold.
  @US-XM-07
  Scenario: A contributed key that is not the canonical form of the declared int value stops startup
    Given the INT feature "SkewedRetries" is published with flag key "skewed-retries"
    And an earlier edition of "SkewedRetries" dispatched on string values
    And the module "stale" contributes the variant "StaleRetries" for the key "01" of the edition it was compiled against
    When the typed application starts with that module on its classpath
    Then typed startup is refused before any feature proxy exists
    And the typed refusal names the key "01" and the canonical form "1" for flag "skewed-retries"
    And the typed refusal names the contributing class "StaleRetries"
    And the typed refusal tells the operator to contribute the canonical form of the value

  @US-XM-07
  Scenario: A contributed key the declared int value cannot hold at all stops startup instead of crashing the proxy factory
    Given the INT feature "SkewedRetries" is published with flag key "skewed-retries"
    And an earlier edition of "SkewedRetries" dispatched on string values
    And the module "stale" contributes the variant "StaleRetries" for the key "PREMIUM" of the edition it was compiled against
    When the typed application starts with that module on its classpath
    Then typed startup is refused before any feature proxy exists
    And the typed refusal is not a number-format failure raised from inside generated code
    And the typed refusal names the key "PREMIUM" and the declared value type "INT" for flag "skewed-retries"
    And the typed refusal names the contributing class "StaleRetries"

  @US-XM-07
  Scenario: A contributed key no boolean value can take stops startup instead of being read as false
    Given the BOOLEAN feature "SkewedGate" is published with flag key "skewed-gate"
    And an earlier edition of "SkewedGate" dispatched on string values
    And the module "stale" contributes the variant "StaleGate" for the key "yes" of the edition it was compiled against
    When the typed application starts with that module on its classpath
    Then typed startup is refused before any feature proxy exists
    And the typed refusal names the key "yes" and the declared value type "BOOLEAN" for flag "skewed-gate"
    And the typed refusal names the contributing class "StaleGate"

  # The discriminator for the three refusals above: the guard refuses a key the
  # declared type cannot hold, not every key that arrives by this route. Without
  # this observation a guard that refused unconditionally would look identical.
  @US-XM-07
  Scenario: A canonical contributed key arriving by the same route is admitted and dispatches
    Given the INT feature "SkewedRetries" is published with flag key "skewed-retries"
    And an earlier edition of "SkewedRetries" dispatched on string values
    And the module "stale" contributes the variant "StaleRetries" for the key "7" of the edition it was compiled against
    When the typed application starts with that module on its classpath
    Then typed startup completes and hands the application a dispatcher
    And the admitted variant "StaleRetries" handles the typed call for flag value "7"

  @US-XM-07
  Scenario: A contributing module that declares the wrong value attribute for a typed feature fails its own build
    Given the INT feature "CompiledRetries" is published with flag key "compiled-retries" in a module of its own
    When another module compiles the variant "WrongAttribute" declaring a string value for that feature
    Then that module's build fails on the value-type mismatch
    And the mismatch error names the variant "WrongAttribute" and the attribute "intValue"

  # Not a scenario, a recorded conservation obligation: metadata that reports no
  # declared value type -- everything generated by FlagZen 1.1.x and every
  # hand-written FeatureMetadata, including this suite's own fixtures -- must pass
  # its keys through untouched, because "unknown type" is not "string type". Every
  # other runtime-dispatch scenario in this same verification run is served by such
  # hand-written metadata, so a guard that judged an unknown type would fail those
  # scenarios rather than pass silently here.
