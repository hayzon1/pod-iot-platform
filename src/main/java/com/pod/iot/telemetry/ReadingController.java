package com.pod.iot.telemetry;

import com.pod.iot.common.ApiException;
import com.pod.iot.common.PageResponse;
import com.pod.iot.common.SqlFilter;
import com.pod.iot.common.SqlTime;
import com.pod.iot.device.DeviceService;
import com.pod.iot.reading.Parameter;
import com.pod.iot.telemetry.TelemetryDtos.ReadingResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
class ReadingController {

    private final DeviceService deviceService;
    private final ReadingRepository readings;

    ReadingController(DeviceService deviceService, ReadingRepository readings) {
        this.deviceService = deviceService;
        this.readings = readings;
    }

    /** Newest first. "from" is inclusive and "to" is exclusive, so back-to-back ranges never overlap. */
    @GetMapping("/api/v1/devices/{deviceId}/readings")
    PageResponse<ReadingResponse> list(
            @PathVariable String deviceId,
            @RequestParam(required = false) String parameter,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw ApiException.validation("from", "must be before to");
        }
        String code = parameter == null ? null : Parameter.fromCode(parameter)
                .orElseThrow(() -> ApiException.validation("parameter", "must be one of: " + Parameter.supportedCodes()))
                .code();

        SqlFilter filter = new SqlFilter()
                .and("device_id = :deviceId", "deviceId", deviceService.require(deviceId).id())
                .andIfPresent("parameter = :parameter", "parameter", code)
                .andIfPresent("recorded_at >= :from", "from", SqlTime.param(from))
                .andIfPresent("recorded_at < :to", "to", SqlTime.param(to));
        return PageResponse.of(readings.find(filter, page, size), page, size, readings.count(filter));
    }
}
