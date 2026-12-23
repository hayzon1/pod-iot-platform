package com.pod.iot.telemetry;

import com.pod.iot.reading.Parameter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class TelemetryDtos {

    private TelemetryDtos() {
    }

    /** deviceId is optional because it is already in the URL. When present it must match. */
    public record TelemetryRequest(String deviceId, List<ReadingInput> readings) {
    }

    public record ReadingInput(String parameter, BigDecimal value, String unit, Instant recordedAt) {
    }

    /** replayed is true when this Idempotency-Key was already processed and nothing was stored again. */
    public record TelemetryResponse(String deviceId, int received, int accepted, int duplicates, boolean replayed) {
    }

    public record ReadingResponse(Parameter parameter, BigDecimal value, String unit, Instant recordedAt,
                                  Instant receivedAt) {
    }
}
