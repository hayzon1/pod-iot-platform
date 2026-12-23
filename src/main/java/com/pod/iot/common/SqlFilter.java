package com.pod.iot.common;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds a WHERE clause from optional filters.
 * Conditions are fixed strings written in the repositories. User input only ever travels as a bound parameter.
 */
public final class SqlFilter {

    private final List<String> conditions = new ArrayList<>();
    private final Map<String, Object> params = new HashMap<>();

    public SqlFilter and(String condition) {
        conditions.add(condition);
        return this;
    }

    public SqlFilter and(String condition, String name, Object value) {
        params.put(name, value);
        return and(condition);
    }

    /** Adds the condition only when the value is present. */
    public SqlFilter andIfPresent(String condition, String name, Object value) {
        return value == null ? this : and(condition, name, value);
    }

    public String where() {
        return conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
    }

    public Map<String, Object> params() {
        return Map.copyOf(params);
    }

    public Map<String, Object> pageParams(int page, int size) {
        Map<String, Object> all = new HashMap<>(params);
        all.put("limit", size);
        all.put("offset", (long) page * size);
        return all;
    }
}
