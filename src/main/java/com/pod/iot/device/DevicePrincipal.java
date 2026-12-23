package com.pod.iot.device;

/** The device behind a telemetry request, taken from its API key. */
public record DevicePrincipal(long id, String deviceId) {
}
