package com.flagzen.examples.hooks;

import com.flagzen.Variant;

@Variant(value = "SEMANTIC", of = SearchRanking.class)
public class SemanticRanking implements SearchRanking {
    @Override
    public String rank(String query) {
        return "semantic:" + query;
    }
}
