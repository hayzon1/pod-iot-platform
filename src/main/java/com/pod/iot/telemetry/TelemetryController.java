package com.pod.iot.telemetry;

import com.pod.iot.common.ApiException;
import com.pod.iot.device.DevicePrincipal;
import com.pod.iot.reading.Reading;
import com.pod.iot.telemetry.TelemetryDtos.TelemetryRequest;
import com.pod.iot.telemetry.TelemetryDtos.TelemetryResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.regex.Pattern;

@RestController
class TelemetryController {

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9_.:-]{1,100}");

    private final TelemetryValidator validator;
    private final TelemetryService telemetryService;

    TelemetryController(TelemetryValidator validator, TelemetryService telemetryService) {
        this.validator = validator;
        this.telemetryService = telemetryService;
    }

    /** 201 when the batch was processed now, 200 when it is a replay of one that already was. */
    @PostMapping("/api/v1/devices/{deviceId}/telemetry")
    ResponseEntity<TelemetryResponse> submit(
            @PathVariable String deviceId,
            @AuthenticationPrincipal DevicePrincipal device,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody TelemetryRequest request) {
        if (!device.deviceId().equals(deviceId)) {
            throw ApiException.forbidden("This key belongs to a different device");
        }
        if (idempotencyKey != null && !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw ApiException.validation("Idempotency-Key",
                    "must be 1 to 100 letters, digits, dots, colons, dashes or underscores");
        }
        List<Reading> readings = validator.validate(deviceId, request);
        TelemetryResponse response = telemetryService.ingest(device, idempotencyKey, readings);
        return ResponseEntity.status(response.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(response);
    }
}
