package com.pod.iot.device;

import java.time.Instant;
import java.util.Map;

public record Device(long id, String externalId, String name, String site, String location,
                     Map<String, Object> metadata, Instant lastSeenAt, Instant createdAt) {
}
