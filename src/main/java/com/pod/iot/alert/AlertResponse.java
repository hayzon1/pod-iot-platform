package com.pod.iot.alert;

import java.math.BigDecimal;
import java.time.Instant;

record AlertResponse(long id, String deviceId, AlertType type, String parameter, Severity severity, AlertStatus status,
                     String message, BigDecimal triggerValue, int occurrences, Instant openedAt,
                     Instant lastTriggeredAt, Instant resolvedAt) {
}
