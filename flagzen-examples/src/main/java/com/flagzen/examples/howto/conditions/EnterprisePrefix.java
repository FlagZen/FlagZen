package com.flagzen.examples.howto.conditions;

import java.util.function.Predicate;

public class EnterprisePrefix implements Predicate<String> {
    @Override
    public boolean test(String value) {
        return value != null && value.startsWith("enterprise-");
    }
}
