package com.pod.iot.alert;

import java.math.BigDecimal;

record Threshold(String parameter, BigDecimal min, BigDecimal max, Severity severity) {

    boolean isBreachedBy(BigDecimal value) {
        return isBelowMin(value) || (max != null && value.compareTo(max) > 0);
    }

    String describe(BigDecimal value, String unit) {
        boolean low = isBelowMin(value);
        return "%s is %s %s, %s the limit of %s".formatted(
                parameter, plain(value), unit, low ? "below" : "above", plain(low ? min : max));
    }

    private boolean isBelowMin(BigDecimal value) {
        return min != null && value.compareTo(min) < 0;
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
