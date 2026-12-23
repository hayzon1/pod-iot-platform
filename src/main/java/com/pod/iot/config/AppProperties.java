package com.pod.iot.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/** All tunable settings. The application refuses to start if a value is missing or unsafe. */
@Validated
@ConfigurationProperties("app")
public record AppProperties(
        @Valid @NotNull Jwt jwt,
        @Valid @NotNull Auth auth,
        @Valid @NotNull Status status,
        @Valid @NotNull Telemetry telemetry,
        @Valid @NotNull RateLimit rateLimit) {

    public record Jwt(
            @NotBlank @Size(min = 32, message = "must be at least 32 characters") String secret,
            @NotBlank String issuer,
            @NotNull Duration ttl) {

        /** Keeps the secret out of logs if this record is ever printed. */
        @Override
        public String toString() {
            return "Jwt[issuer=" + issuer + ", ttl=" + ttl + "]";
        }
    }

    public record Auth(boolean registrationEnabled, String adminEmail, String adminPassword) {

        @Override
        public String toString() {
            return "Auth[registrationEnabled=" + registrationEnabled + "]";
        }
    }

    public record Status(@NotNull Duration onlineWithin, @NotNull Duration offlineAfter) {
    }

    public record Telemetry(@Min(1) int maxBatchSize, @NotNull Duration maxFutureSkew, @NotNull Duration maxAge) {
    }

    public record RateLimit(@Min(1) int authPerMinute, @Min(1) int telemetryPerMinute) {
    }
}
