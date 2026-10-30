package com.flagzen.examples.howto.customprovider;

import com.flagzen.EvaluationContext;
import com.flagzen.spi.FlagProvider;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

public class CustomFlagProvider implements FlagProvider {

    /** Stands in for the database, API or configuration service. */
    final Map<String, String> store = new ConcurrentHashMap<>();
    final Map<String, String> perUserStore = new ConcurrentHashMap<>();

    @Override
    public Optional<String> getString(String key) {
        String value = fetchFromDatabase(key);
        return Optional.ofNullable(value);
    }

    @Override
    public OptionalInt getInt(String key) {
        Integer value = fetchIntFromDatabase(key);
        return value != null ? OptionalInt.of(value) : OptionalInt.empty();
    }

    @Override
    public Optional<Boolean> getBoolean(String key) {
        Boolean value = fetchBooleanFromDatabase(key);
        return Optional.ofNullable(value);
    }

    @Override
    public Optional<String> getString(String key, EvaluationContext context) {
        String userId = context.targetingKey();
        String plan = (String) context.attributes().get("plan");

        String value = fetchForUser(key, userId, plan);
        return Optional.ofNullable(value);
    }

    @Override
    public OptionalInt getInt(String key, EvaluationContext context) {
        String userId = context.targetingKey();
        Integer value = fetchIntForUser(key, userId);
        return value != null ? OptionalInt.of(value) : OptionalInt.empty();
    }

    private String fetchFromDatabase(String key) {
        return store.get(key);
    }

    private Integer fetchIntFromDatabase(String key) {
        String value = store.get(key);
        return value == null ? null : Integer.valueOf(value);
    }

    private Boolean fetchBooleanFromDatabase(String key) {
        String value = store.get(key);
        return value == null ? null : Boolean.valueOf(value);
    }

    private String fetchForUser(String key, String userId, String plan) {
        String value = perUserStore.get(key + "@" + userId + "/" + plan);
        return value != null ? value : store.get(key);
    }

    private Integer fetchIntForUser(String key, String userId) {
        String value = perUserStore.get(key + "@" + userId);
        return value != null ? Integer.valueOf(value) : fetchIntFromDatabase(key);
    }
}
