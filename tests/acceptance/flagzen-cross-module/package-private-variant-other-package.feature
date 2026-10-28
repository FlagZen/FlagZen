Feature: Package-private variant dispatch regardless of where the variant lives
  As a Java developer who keeps a feature's variant implementations out of his
  library's public surface,
  I want a top-level package-private @Variant class to stay buildable and
  dispatchable wherever it is declared — the feature's own package, another
  package of the feature's own module, or another module entirely,
  so that a variant is an implementation detail no consumer can import or
  subclass, and choosing where to put it never forces me to widen it to public.

  # The driving case. A package-private variant in ANOTHER PACKAGE OF THE
  # FEATURE'S OWN MODULE is the arrangement a developer reaches for first — one
  # library, an api package and an impl package — and it is the one that does not
  # work yet. The two scenarios below it are the arrangements that already work;
  # they are kept here as the guards that say the fix narrowed the rule rather
  # than emptying it.

  @US-XM-11
  Scenario: A module with a package-private variant in another of its own packages builds
    Given the module publishes the feature "SameModuleCheckout" with flag key "same-module-checkout" declaring the variant values "CLASSIC, HIDDEN"
    And that same module implements "HIDDEN" with the package-private variant "HiddenSameModuleCheckout" in another of its own packages
    And that same module implements "CLASSIC" with the public variant "ClassicSameModuleCheckout" in that same other package
    When the developer builds that module
    Then that module compiles

  @US-XM-11
  Scenario: The package-private variant in another of the module's own packages handles its dispatch
    Given the module publishes the feature "SameModuleCheckout" with flag key "same-module-checkout" declaring the variant values "CLASSIC, HIDDEN"
    And that same module implements "HIDDEN" with the package-private variant "HiddenSameModuleCheckout" in another of its own packages
    And that same module implements "CLASSIC" with the public variant "ClassicSameModuleCheckout" in that same other package
    And that module was built
    When the application starts over that module
    Then flag value "HIDDEN" is served by the package-private "HiddenSameModuleCheckout" variant
    And flag value "CLASSIC" is still served by the public "ClassicSameModuleCheckout" variant beside it
    And the feature's own metadata still carries the public "ClassicSameModuleCheckout" variant
    And the same-module startup raised no refusal

  @US-XM-02
  Scenario: A package-private variant in the feature's own package handles the dispatch
    Given the feature "SamePackageCheckout" declares flag key "same-package-checkout"
    And the variant "ClassicSamePackageCheckout" for value "CLASSIC" is package-private in that feature's own package
    And the same-package flag provider returns "CLASSIC" for "same-package-checkout"
    When the developer resolves "SamePackageCheckout" through the same-package dispatcher
    Then the package-private "ClassicSamePackageCheckout" variant handles the call
    And the same-package dispatch raised no refusal

  @US-XM-03
  Scenario: A package-private variant in another module still handles the dispatch
    Given the feature "ForeignPackageCheckout" is published by a module holding no variant class, with flag key "foreign-package-checkout"
    And the variant "ClassicForeignPackageCheckout" for value "CLASSIC" is package-private in another module and another package
    And the foreign-package flag provider returns "CLASSIC" for "foreign-package-checkout"
    When the developer resolves "ForeignPackageCheckout" through the foreign-package dispatcher
    Then the package-private variant from the other module returns "classic-foreign-package"
    And the foreign-package dispatch raised no access failure
