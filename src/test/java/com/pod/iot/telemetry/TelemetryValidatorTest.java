package com.pod.iot.telemetry;

import com.pod.iot.TestSettings;
import com.pod.iot.common.ApiException;
import com.pod.iot.common.FieldIssue;
import com.pod.iot.reading.Parameter;
import com.pod.iot.reading.Reading;
import com.pod.iot.telemetry.TelemetryDtos.ReadingInput;
import com.pod.iot.telemetry.TelemetryDtos.TelemetryRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static com.pod.iot.TestSettings.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class TelemetryValidatorTest {

    private final TelemetryValidator validator =
            new TelemetryValidator(TestSettings.properties(), TestSettings.CLOCK);

    @Test
    void normalisesUnitSpellingAndValue() {
        List<Reading> readings = validator.validate("D-1", request(reading("Temperature", "28.4", "c", NOW)));

        assertThat(readings).containsExactly(
                new Reading(Parameter.TEMPERATURE, new BigDecimal("28.400000"), NOW));
    }

    @ParameterizedTest
    @CsvSource({
            "humidity,    50,             %,    parameter",
            "ph,          7.2,            NTU,  unit",
            "ph,          14.1,           pH,   value",
            "ph,          ,               pH,   value",
            "turbidity,   1e-999999999,   NTU,  value"
    })
    void rejectsBadReadings(String parameter, String value, String unit, String expectedField) {
        assertThat(issuesFor(reading(parameter, value, unit, NOW)))
                .extracting(FieldIssue::field).containsExactly("readings[0]." + expectedField);
    }

    @Test
    void acceptsSmallClockDriftButRejectsFarFutureAndVeryOldReadings() {
        assertThat(validator.validate("D-1", request(ph(NOW.plus(Duration.ofMinutes(5)))))).hasSize(1);
        assertThat(validator.validate("D-1", request(ph(NOW.minus(Duration.ofDays(3)))))).hasSize(1);

        assertThat(issuesFor(ph(NOW.plus(Duration.ofHours(3))))).hasSize(1);
        assertThat(issuesFor(ph(NOW.minus(Duration.ofDays(31))))).hasSize(1);
        assertThat(issuesFor(ph(null))).hasSize(1);
    }

    @Test
    void reportsEveryProblemWithItsPosition() {
        assertThat(issuesFor(ph(NOW), null, reading("ph", "99", "pH", NOW)))
                .extracting(FieldIssue::field).containsExactly("readings[1]", "readings[2].value");
    }

    @Test
    void rejectsEmptyAndOversizedBatches() {
        assertThat(issuesFor()).extracting(FieldIssue::field).containsExactly("readings");
        assertThat(issuesFor(Collections.nCopies(4, ph(NOW)).toArray(ReadingInput[]::new)))
                .extracting(FieldIssue::field).containsExactly("readings");
    }

    @Test
    void rejectsBodyForAnotherDevice() {
        ApiException ex = catchThrowableOfType(ApiException.class,
                () -> validator.validate("D-1", new TelemetryRequest("D-2", List.of(ph(NOW)))));
        assertThat(ex.details()).extracting(FieldIssue::field).containsExactly("deviceId");
    }

    private List<FieldIssue> issuesFor(ReadingInput... readings) {
        ApiException ex = catchThrowableOfType(ApiException.class,
                () -> validator.validate("D-1", request(readings)));
        assertThat(ex).isNotNull();
        return ex.details();
    }

    private static TelemetryRequest request(ReadingInput... readings) {
        return new TelemetryRequest(null, Arrays.asList(readings));
    }

    private static ReadingInput ph(Instant recordedAt) {
        return reading("ph", "7.2", "pH", recordedAt);
    }

    private static ReadingInput reading(String parameter, String value, String unit, Instant recordedAt) {
        return new ReadingInput(parameter, value == null ? null : new BigDecimal(value), unit, recordedAt);
    }
}
