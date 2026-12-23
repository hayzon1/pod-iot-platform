package com.pod.iot.common;

import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;

import java.time.Instant;
import java.util.List;

/** The one error shape used by every endpoint, including security failures. */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String code,
        String message,
        String path,
        String requestId,
        List<FieldIssue> details) {

    public static ErrorResponse of(HttpStatusCode status, String code, String message, String path,
                                   List<FieldIssue> details) {
        return new ErrorResponse(Instant.now(), status.value(), code, message, path,
                MDC.get(RequestLoggingFilter.REQUEST_ID), details);
    }
}
