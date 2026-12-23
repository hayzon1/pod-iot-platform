package com.pod.iot.telemetry;

import com.pod.iot.alert.AlertService;
import com.pod.iot.common.ApiException;
import com.pod.iot.common.Hashing;
import com.pod.iot.device.DevicePrincipal;
import com.pod.iot.device.DeviceRepository;
import com.pod.iot.reading.Parameter;
import com.pod.iot.reading.Reading;
import com.pod.iot.telemetry.BatchRepository.StoredBatch;
import com.pod.iot.telemetry.TelemetryDtos.TelemetryResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class TelemetryService {

    private static final Logger log = LoggerFactory.getLogger(TelemetryService.class);

    private final DeviceRepository devices;
    private final BatchRepository batches;
    private final ReadingRepository readings;
    private final AlertService alerts;
    private final Clock clock;

    TelemetryService(DeviceRepository devices, BatchRepository batches, ReadingRepository readings,
                     AlertService alerts, Clock clock) {
        this.devices = devices;
        this.batches = batches;
        this.readings = readings;
        this.alerts = alerts;
        this.clock = clock;
    }

    /** Everything here commits together or not at all, so a failed request is always safe to retry. */
    @Transactional
    public TelemetryResponse ingest(DevicePrincipal device, String idempotencyKey, List<Reading> batch) {
        Instant now = clock.instant();
        devices.markSeen(device.id(), now);
        alerts.deviceReported(device.id(), now);

        if (idempotencyKey != null) {
            String payloadHash = hash(batch);
            if (!batches.claim(device.id(), idempotencyKey, payloadHash, now)) {
                return replay(device, idempotencyKey, payloadHash, batch.size());
            }
        }

        Map<Parameter, Instant> latestBefore = latestTimes(device.id(), batch);
        List<Reading> stored = readings.insertNew(device.id(), batch, now);
        alerts.evaluate(device.id(), newerThan(latestBefore, stored), now);

        int accepted = stored.size();
        int duplicates = batch.size() - accepted;
        if (idempotencyKey != null) {
            batches.saveResult(device.id(), idempotencyKey, accepted, duplicates);
        }
        log.info("Telemetry stored: device={} accepted={} duplicates={}", device.deviceId(), accepted, duplicates);
        return new TelemetryResponse(device.deviceId(), batch.size(), accepted, duplicates, false);
    }

    private Map<Parameter, Instant> latestTimes(long deviceId, List<Reading> batch) {
        Map<Parameter, Instant> latest = new EnumMap<>(Parameter.class);
        batch.stream().map(Reading::parameter).distinct().forEach(parameter ->
                readings.latestTime(deviceId, parameter).ifPresent(time -> latest.put(parameter, time)));
        return latest;
    }

    /** Late readings are stored as history, but only newer ones may change the current alert state. */
    private static List<Reading> newerThan(Map<Parameter, Instant> latest, List<Reading> stored) {
        return stored.stream()
                .filter(r -> r.recordedAt().isAfter(latest.getOrDefault(r.parameter(), Instant.MIN)))
                .sorted(Comparator.comparing(Reading::recordedAt))
                .toList();
    }

    private TelemetryResponse replay(DevicePrincipal device, String idempotencyKey, String payloadHash, int received) {
        StoredBatch stored = batches.get(device.id(), idempotencyKey);
        if (!stored.payloadHash().equals(payloadHash)) {
            throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED",
                    "This Idempotency-Key was already used with different readings");
        }
        log.info("Telemetry replayed: device={}", device.deviceId());
        return new TelemetryResponse(device.deviceId(), received, stored.accepted(), stored.duplicates(), true);
    }

    /** Hashes the normalised readings, so differences in JSON formatting do not matter. */
    private static String hash(List<Reading> batch) {
        return Hashing.sha256Hex(batch.stream()
                .map(r -> r.parameter().code() + "|" + r.value().toPlainString() + "|" + r.recordedAt())
                .collect(Collectors.joining("\n")));
    }
}
