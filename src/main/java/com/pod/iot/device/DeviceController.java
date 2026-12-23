package com.pod.iot.device;

import com.pod.iot.common.PageResponse;
import com.pod.iot.device.DeviceDtos.ApiKeyResponse;
import com.pod.iot.device.DeviceDtos.DeviceCreatedResponse;
import com.pod.iot.device.DeviceDtos.DeviceResponse;
import com.pod.iot.device.DeviceDtos.RegisterDeviceRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/devices")
class DeviceController {

    private final DeviceService deviceService;

    DeviceController(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    DeviceCreatedResponse register(@Valid @RequestBody RegisterDeviceRequest request) {
        return deviceService.register(request);
    }

    @PostMapping("/{deviceId}/api-key")
    ApiKeyResponse rotateKey(@PathVariable String deviceId) {
        return deviceService.rotateKey(deviceId);
    }

    @GetMapping("/{deviceId}")
    DeviceResponse get(@PathVariable String deviceId) {
        return deviceService.get(deviceId);
    }

    @GetMapping
    PageResponse<DeviceResponse> list(
            @RequestParam(required = false) String site,
            @RequestParam(required = false) DeviceStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return deviceService.list(site, status, page, size);
    }
}
