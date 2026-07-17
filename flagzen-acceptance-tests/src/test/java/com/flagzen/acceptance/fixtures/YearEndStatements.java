package com.flagzen.acceptance.fixtures;

/**
 * Test fixture: compiled seasonal feature for dead-flag report acceptance
 * tests (slice-05). Never dispatched in a July observation window, so the
 * report lists it as a candidate the developer judges against the window.
 */
public interface YearEndStatements {
    String generate();
}
