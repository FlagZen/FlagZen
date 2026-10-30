package com.flagzen.acceptance.fixtures.alpha;

/**
 * Test fixture: feature interface sharing its simple name with a type in another package.
 */
public interface Invoice {
    /**
     * Returns the package that owns this variant.
     *
     * @return the owning package label
     */
    String origin();
}
