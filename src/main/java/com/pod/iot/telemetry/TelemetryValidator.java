package com.pod.iot.telemetry;

import com.pod.iot.common.ApiException;
import com.pod.iot.common.FieldIssue;
import com.pod.iot.config.AppProperties;
import com.pod.iot.reading.Parameter;
import com.pod.iot.reading.Reading;
import com.pod.iot.telemetry.TelemetryDtos.ReadingInput;
import com.pod.iot.telemetry.TelemetryDtos.TelemetryRequest;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks and normalises a batch. A batch with any bad reading is rejected as a whole, and the response lists
 * every problem with its position, so the device or its operator can fix the batch in one go.
 */
@Component
public class TelemetryValidator {

    private static final int STORED_DECIMALS = 6;
    /** Refuses numbers such as 1e-999999999 before any arithmetic, because expanding them would exhaust memory. */
    private static final int MAX_SCALE = 40;

    private final AppProperties.Telemetry limits;
    private final Clock clock;

    public TelemetryValidator(AppProperties properties, Clock clock) {
        this.limits = properties.telemetry();
        this.clock = clock;
    }

    public List<Reading> validate(String deviceId, TelemetryRequest request) {
        if (request.deviceId() != null && !request.deviceId().equals(deviceId)) {
            throw ApiException.validation("deviceId", "must match the device in the URL");
        }
        List<ReadingInput> inputs = request.readings();
        if (inputs == null || inputs.isEmpty()) {
            throw ApiException.validation("readings", "must contain at least one reading");
        }
        if (inputs.size() > limits.maxBatchSize()) {
            throw ApiException.validation("readings", "must contain at most " + limits.maxBatchSize() + " readings");
        }

        Instant now = clock.instant();
        List<FieldIssue> issues = new ArrayList<>();
        List<Reading> readings = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            int before = issues.size();
            ReadingInput input = inputs.get(i);
            check(input, "readings[" + i + "]", now, issues);
            if (issues.size() == before) {
                readings.add(normalise(input));
            }
        }
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }
        return readings;
    }

    private void check(ReadingInput input, String path, Instant now, List<FieldIssue> issues) {
        if (input == null) {
            issues.add(new FieldIssue(path, "must not be null"));
            return;
        }
        Parameter parameter = Parameter.fromCode(input.parameter()).orElse(null);
        if (parameter == null) {
            issues.add(new FieldIssue(path + ".parameter", "must be one of: " + Parameter.supportedCodes()));
        }
        if (parameter != null && !parameter.acceptsUnit(input.unit())) {
            issues.add(new FieldIssue(path + ".unit", "must be " + parameter.unit()));
        }
        checkValue(input.value(), parameter, path + ".value", issues);
        checkTime(input.recordedAt(), path + ".recordedAt", now, issues);
    }

    private static void checkValue(BigDecimal value, Parameter parameter, String path, List<FieldIssue> issues) {
        if (value == null) {
            issues.add(new FieldIssue(path, "is required"));
        } else if (Math.abs((long) value.scale()) > MAX_SCALE) {
            issues.add(new FieldIssue(path, "is out of range"));
        } else if (parameter != null && !parameter.isPlausible(value)) {
            issues.add(new FieldIssue(path, "must be between " + parameter.min() + " and " + parameter.max()));
        }
    }

    private void checkTime(Instant recordedAt, String path, Instant now, List<FieldIssue> issues) {
        if (recordedAt == null) {
            issues.add(new FieldIssue(path, "is required"));
        } else if (recordedAt.isAfter(now.plus(limits.maxFutureSkew()))) {
            issues.add(new FieldIssue(path, "is too far in the future, check the device clock"));
        } else if (recordedAt.isBefore(now.minus(limits.maxAge()))) {
            issues.add(new FieldIssue(path, "is older than " + limits.maxAge().toDays() + " days"));
        }
    }

    /** Rounds to what the database stores, so the same reading always compares equal. */
    private static Reading normalise(ReadingInput input) {
        return new Reading(
                Parameter.fromCode(input.parameter()).orElseThrow(),
                input.value().setScale(STORED_DECIMALS, RoundingMode.HALF_UP),
                input.recordedAt().truncatedTo(ChronoUnit.MICROS));
    }
}
