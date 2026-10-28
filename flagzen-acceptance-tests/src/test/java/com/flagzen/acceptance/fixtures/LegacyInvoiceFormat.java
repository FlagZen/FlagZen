package com.flagzen.acceptance.fixtures;

/**
 * Test fixture: compiled-but-never-dispatched feature for dead-flag report
 * acceptance tests (slice-05). Exists so the {@code ServiceLoader} inventory
 * contains a feature with zero observed dispatches.
 */
public interface LegacyInvoiceFormat {
    String render();
}
