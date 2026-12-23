package com.pod.iot.reading;

import java.math.BigDecimal;
import java.time.Instant;

/** A reading that has passed validation. Its unit is always {@code parameter.unit()}. */
public record Reading(Parameter parameter, BigDecimal value, Instant recordedAt) {
}
