package com.flagzen.processor;

import com.squareup.javapoet.CodeBlock;

import java.util.List;
import java.util.Map;

/**
 * Builds the {@code return} statement of a generated method that returns an immutable
 * map literal.
 *
 * <p>Uses {@code Map.ofEntries}, never the {@code Map.of(k1, v1, ...)} overloads: those
 * stop at ten pairs, so a feature with an eleventh variant value would generate code
 * that does not compile.
 */
final class GeneratedMaps {

    private GeneratedMaps() {
    }

    /**
     * Returns {@code return Map.of()} for no entries, otherwise
     * {@code return Map.ofEntries(Map.entry(k, v), ...)}.
     *
     * @param entries each entry's key and value, as {@code k, v} code
     */
    static CodeBlock returnMapOf(List<CodeBlock> entries) {
        if (entries.isEmpty()) {
            return CodeBlock.of("return $T.of()", Map.class);
        }
        CodeBlock.Builder map = CodeBlock.builder().add("return $T.ofEntries(", Map.class);
        for (int i = 0; i < entries.size(); i++) {
            map.add(i == 0 ? "\n    $T.entry($L)" : ",\n    $T.entry($L)", Map.class, entries.get(i));
        }
        return map.add(")").build();
    }
}
