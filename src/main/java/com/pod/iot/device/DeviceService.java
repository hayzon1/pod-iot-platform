package com.pod.iot.device;

import com.pod.iot.common.ApiException;
import com.pod.iot.common.PageResponse;
import com.pod.iot.common.SqlFilter;
import com.pod.iot.common.SqlTime;
import com.pod.iot.device.DeviceDtos.ApiKeyResponse;
import com.pod.iot.device.DeviceDtos.DeviceCreatedResponse;
import com.pod.iot.device.DeviceDtos.DeviceResponse;
import com.pod.iot.device.DeviceDtos.RegisterDeviceRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class DeviceService {

    private static final Logger log = LoggerFactory.getLogger(DeviceService.class);

    private final DeviceRepository devices;
    private final DeviceStatusRule statusRule;

    DeviceService(DeviceRepository devices, DeviceStatusRule statusRule) {
        this.devices = devices;
        this.statusRule = statusRule;
    }

    DeviceCreatedResponse register(RegisterDeviceRequest request) {
        String apiKey = DeviceKeys.generate();
        Map<String, Object> metadata = request.metadata() == null ? Map.of() : request.metadata();
        Device device = devices.insertIfAbsent(request.deviceId(), request.name().trim(), request.site().trim(),
                        request.location(), metadata, DeviceKeys.hash(apiKey))
                .orElseThrow(() -> ApiException.conflict("DEVICE_EXISTS",
                        "Device " + request.deviceId() + " is already registered"));
        log.info("Device registered: {}", device.externalId());
        return new DeviceCreatedResponse(toResponse(device), apiKey);
    }

    /** The old key stops working immediately. */
    ApiKeyResponse rotateKey(String deviceId) {
        String apiKey = DeviceKeys.generate();
        if (!devices.replaceApiKeyHash(deviceId, DeviceKeys.hash(apiKey))) {
            throw notFound(deviceId);
        }
        log.info("Device key rotated: {}", deviceId);
        return new ApiKeyResponse(deviceId, apiKey);
    }

    DeviceResponse get(String deviceId) {
        return toResponse(require(deviceId));
    }

    public Device require(String deviceId) {
        return devices.findByExternalId(deviceId).orElseThrow(() -> notFound(deviceId));
    }

    PageResponse<DeviceResponse> list(String site, DeviceStatus status, int page, int size) {
        SqlFilter filter = new SqlFilter().andIfPresent("site = :site", "site", site);
        if (status != null) {
            addStatus(filter, status);
        }
        List<DeviceResponse> items = devices.find(filter, page, size).stream().map(this::toResponse).toList();
        return PageResponse.of(items, page, size, devices.count(filter));
    }

    /** The same rule as {@link DeviceStatusRule#of}, written as SQL so the database can filter and page. */
    private void addStatus(SqlFilter filter, DeviceStatus status) {
        Object online = SqlTime.param(statusRule.onlineCutoff());
        Object offline = SqlTime.param(statusRule.offlineCutoff());
        switch (status) {
            case ONLINE -> filter.and("last_seen_at >= :online", "online", online);
            case STALE -> filter.and("last_seen_at < :online", "online", online)
                    .and("last_seen_at >= :offline", "offline", offline);
            case OFFLINE -> filter.and("(last_seen_at IS NULL OR last_seen_at < :offline)", "offline", offline);
        }
    }

    private DeviceResponse toResponse(Device device) {
        return new DeviceResponse(device.externalId(), device.name(), device.site(), device.location(),
                device.metadata(), statusRule.of(device.lastSeenAt()), device.lastSeenAt(), device.createdAt());
    }

    private static ApiException notFound(String deviceId) {
        return ApiException.notFound("Device " + deviceId + " does not exist");
    }
}
