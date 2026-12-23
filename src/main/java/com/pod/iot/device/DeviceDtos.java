package com.pod.iot.device;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;

final class DeviceDtos {

    private DeviceDtos() {
    }

    record RegisterDeviceRequest(
            @NotNull
            @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]{2,63}",
                    message = "must be 3 to 64 letters, digits, dashes or underscores")
            String deviceId,
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 120) String site,
            @Size(max = 200) String location,
            @Size(max = 50, message = "must have at most 50 entries") Map<String, Object> metadata) {
    }

    record DeviceResponse(String deviceId, String name, String site, String location, Map<String, Object> metadata,
                          DeviceStatus status, Instant lastSeenAt, Instant createdAt) {
    }

    /** The only responses that ever contain a device key. */
    record DeviceCreatedResponse(DeviceResponse device, String apiKey) {
    }

    record ApiKeyResponse(String deviceId, String apiKey) {
    }
}
