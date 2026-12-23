package com.pod.iot.reading;

import com.fasterxml.jackson.annotation.JsonValue;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The allowlist of supported parameters.
 * min and max are what a sensor could physically report. They catch broken data and are not alert limits.
 */
public enum Parameter {
    PH("ph", "pH", "0", "14", List.of("ph")),
    TEMPERATURE("temperature", "°C", "-50", "150", List.of("°c", "c", "celsius")),
    TURBIDITY("turbidity", "NTU", "0", "10000", List.of("ntu")),
    DISSOLVED_OXYGEN("dissolved_oxygen", "mg/L", "0", "50", List.of("mg/l")),
    // The micro sign has two Unicode forms, U+00B5 and U+03BC. Devices send either, or a plain "u".
    CONDUCTIVITY("conductivity", "µS/cm", "0", "200000", List.of("\u00b5s/cm", "\u03bcs/cm", "us/cm"));

    private final String code;
    private final String unit;
    private final BigDecimal min;
    private final BigDecimal max;
    private final List<String> acceptedUnits;

    Parameter(String code, String unit, String min, String max, List<String> acceptedUnits) {
        this.code = code;
        this.unit = unit;
        this.min = new BigDecimal(min);
        this.max = new BigDecimal(max);
        this.acceptedUnits = acceptedUnits;
    }

    public static Optional<Parameter> fromCode(String code) {
        return code == null ? Optional.empty()
                : Arrays.stream(values()).filter(p -> p.code.equals(code.trim().toLowerCase(Locale.ROOT))).findFirst();
    }

    public static String supportedCodes() {
        return Arrays.stream(values()).map(Parameter::code).collect(Collectors.joining(", "));
    }

    public boolean acceptsUnit(String candidate) {
        return candidate != null && acceptedUnits.contains(candidate.trim().toLowerCase(Locale.ROOT));
    }

    public boolean isPlausible(BigDecimal value) {
        return value.compareTo(min) >= 0 && value.compareTo(max) <= 0;
    }

    @JsonValue
    public String code() {
        return code;
    }

    /** The one spelling of the unit that is stored and returned. */
    public String unit() {
        return unit;
    }

    public BigDecimal min() {
        return min;
    }

    public BigDecimal max() {
        return max;
    }
}
