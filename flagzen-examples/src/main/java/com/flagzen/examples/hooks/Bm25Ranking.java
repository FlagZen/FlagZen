package com.flagzen.examples.hooks;

import com.flagzen.Variant;

@Variant(value = "BM25", of = SearchRanking.class)
public class Bm25Ranking implements SearchRanking {
    @Override
    public String rank(String query) {
        return "bm25:" + query;
    }
}
