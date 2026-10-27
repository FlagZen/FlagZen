package com.flagzen.examples.hooks;

import com.flagzen.Feature;

/**
 * Feature observed by the hooks example. Every {@code Variant} enum value has a
 * {@code @Variant} implementation, so the unused-variant compile warning stays silent.
 */
@Feature("search-ranking")
public interface SearchRanking {

    enum Variant { BM25, SEMANTIC }

    String rank(String query);
}
