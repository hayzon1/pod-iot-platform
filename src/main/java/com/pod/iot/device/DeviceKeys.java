package com.pod.iot.device;

import com.pod.iot.common.Hashing;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * Device keys are 256 random bits, so a fast SHA-256 hash is enough. BCrypt exists to slow down guessing of
 * weak human passwords, and running it on every telemetry request would only waste CPU.
 */
public final class DeviceKeys {

    private static final SecureRandom RANDOM = new SecureRandom();

    private DeviceKeys() {
    }

    public static String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return "pod_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String hash(String apiKey) {
        return Hashing.sha256Hex(apiKey);
    }
}
