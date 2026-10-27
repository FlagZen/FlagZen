package com.flagzen.examples.hooks;

import com.flagzen.Variant;

@Variant(value = "CSV", of = LegacyExport.class)
public class CsvLegacyExport implements LegacyExport {
    @Override
    public String export() {
        return "csv";
    }
}
