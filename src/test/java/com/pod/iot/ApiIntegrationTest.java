package com.pod.iot;

import com.jayway.jsonpath.JsonPath;
import com.pod.iot.alert.AlertService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs the real API, security and SQL against a real PostgreSQL. */
@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(properties = {
        "DB_PASSWORD=unused-the-container-provides-it",
        "app.jwt.secret=test-only-secret-that-is-long-enough-123",
        "app.auth.registration-enabled=true",
        "app.auth.admin-email=admin@test.local",
        "app.auth.admin-password=" + ApiIntegrationTest.PASSWORD,
        "app.status.online-within=PT5M",
        "app.status.offline-after=PT15M",
        "app.monitor.enabled=false",
        "app.rate-limit.auth-per-minute=1000",
        "app.rate-limit.telemetry-per-minute=1000",
        "spring.flyway.locations=classpath:db/migration"
})
class ApiIntegrationTest {

    static final String PASSWORD = "test-password-1";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private AlertService alertService;

    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.sql("TRUNCATE alerts, telemetry_batches, readings, devices").update();
        adminToken = login("admin@test.local");
    }

    // Authentication

    @Test
    void dashboardRoutesNeedAToken() throws Exception {
        mvc.perform(get("/api/v1/devices"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.requestId").isNotEmpty());
        mvc.perform(get("/api/v1/devices").header("Authorization", "Bearer not.a.token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        mvc.perform(json(post("/api/v1/auth/login"),
                        "{\"email\":\"admin@test.local\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registeredUserCanReadButNotRegisterDevices() throws Exception {
        String email = "viewer-" + UUID.randomUUID() + "@test.local";
        String body = "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD);
        mvc.perform(json(post("/api/v1/auth/register"), body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("VIEWER"));
        mvc.perform(json(post("/api/v1/auth/register"), body)).andExpect(status().isConflict());

        String viewer = login(email);
        mvc.perform(get("/api/v1/devices").header("Authorization", "Bearer " + viewer)).andExpect(status().isOk());
        mvc.perform(json(post("/api/v1/devices"), deviceBody("POD-1")).header("Authorization", "Bearer " + viewer))
                .andExpect(status().isForbidden());
    }

    @Test
    void userTokensAndDeviceKeysAreNotInterchangeable() throws Exception {
        String key = registerDevice("POD-1");

        mvc.perform(json(post("/api/v1/devices/POD-1/telemetry"), ph(7.2, Instant.now()))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/devices").header("X-Device-Key", key)).andExpect(status().isUnauthorized());
    }

    // Devices

    @Test
    void duplicateDeviceIsRejected() throws Exception {
        registerDevice("POD-1");

        mvc.perform(asAdmin(json(post("/api/v1/devices"), deviceBody("POD-1"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEVICE_EXISTS"));
    }

    @Test
    void deviceKeyIsShownOnceAndStoredOnlyAsAHash() throws Exception {
        String key = registerDevice("POD-1");

        String stored = jdbc.sql("SELECT api_key_hash FROM devices").query(String.class).single();
        assertThat(stored).hasSize(64).doesNotContain(key);
        mvc.perform(asAdmin(get("/api/v1/devices/POD-1")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(key))))
                .andExpect(jsonPath("$.metadata.model").value("v2"));
    }

    @Test
    void rotatedKeyReplacesTheOldOne() throws Exception {
        String oldKey = registerDevice("POD-1");
        String response = mvc.perform(asAdmin(post("/api/v1/devices/POD-1/api-key")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String newKey = JsonPath.read(response, "$.apiKey");

        send("POD-1", oldKey, null, ph(7.2, Instant.now())).andExpect(status().isUnauthorized());
        send("POD-1", newKey, null, ph(7.2, Instant.now())).andExpect(status().isCreated());
    }

    @Test
    void statusFollowsLastSeenAndCanBeFiltered() throws Exception {
        registerDevice("ONLINE-1");
        registerDevice("STALE-1");
        registerDevice("NEVER-1");
        lastSeen("ONLINE-1", Duration.ofMinutes(1));
        lastSeen("STALE-1", Duration.ofMinutes(10));

        for (String state : new String[]{"ONLINE", "STALE"}) {
            mvc.perform(asAdmin(get("/api/v1/devices").param("status", state)))
                    .andExpect(jsonPath("$.totalItems").value(1))
                    .andExpect(jsonPath("$.items[0].deviceId").value(state + "-1"))
                    .andExpect(jsonPath("$.items[0].status").value(state));
        }
        mvc.perform(asAdmin(get("/api/v1/dashboard/summary")))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.online").value(1))
                .andExpect(jsonPath("$.stale").value(1))
                .andExpect(jsonPath("$.offline").value(1))
                .andExpect(jsonPath("$.alerting").value(0));
    }

    // Telemetry

    @Test
    void invalidTelemetryIsRejectedAndNothingIsStored() throws Exception {
        String key = registerDevice("POD-1");
        String body = """
                {"readings":[
                  {"parameter":"ph","value":7.2,"unit":"pH","recordedAt":"%1$s"},
                  {"parameter":"humidity","value":50,"unit":"%%","recordedAt":"%1$s"},
                  {"parameter":"ph","value":7.2,"unit":"pH","recordedAt":"%2$s"}]}
                """.formatted(Instant.now(), Instant.now().plus(Duration.ofHours(3)));

        send("POD-1", key, null, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details", hasSize(2)))
                .andExpect(jsonPath("$.details[0].field").value("readings[1].parameter"))
                .andExpect(jsonPath("$.details[1].field").value("readings[2].recordedAt"));
        assertThat(rows("readings")).isZero();
    }

    @Test
    void wrongTypesAndBrokenJsonGetTheSameErrorShape() throws Exception {
        String key = registerDevice("POD-1");

        send("POD-1", key, null, "{\"readings\":[{\"parameter\":\"ph\",\"value\":\"7.2\"}]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
        send("POD-1", key, null, "{").andExpect(status().isBadRequest());
        mvc.perform(asAdmin(get("/api/v1/devices").param("size", "0")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details[0].field").value("size"));
    }

    @Test
    void deviceCannotSubmitForAnotherDevice() throws Exception {
        String key = registerDevice("POD-1");
        registerDevice("POD-2");

        send("POD-2", key, null, ph(7.2, Instant.now())).andExpect(status().isForbidden());
    }

    @Test
    void retryWithTheSameIdempotencyKeyReturnsTheFirstResult() throws Exception {
        String key = registerDevice("POD-1");
        String body = ph(7.2, Instant.now());

        send("POD-1", key, "batch-1", body)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.replayed").value(false));
        for (int i = 0; i < 4; i++) {
            send("POD-1", key, "batch-1", body)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accepted").value(1))
                    .andExpect(jsonPath("$.replayed").value(true));
        }
        assertThat(rows("readings")).isEqualTo(1);

        send("POD-1", key, "batch-1", ph(7.9, Instant.now()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void sameReadingWithoutAnIdempotencyKeyIsCountedAsDuplicate() throws Exception {
        String key = registerDevice("POD-1");
        String body = ph(7.2, Instant.now());

        send("POD-1", key, null, body).andExpect(jsonPath("$.accepted").value(1));
        send("POD-1", key, null, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accepted").value(0))
                .andExpect(jsonPath("$.duplicates").value(1));
        assertThat(rows("readings")).isEqualTo(1);
    }

    @Test
    void parallelRetriesStoreOneReadingAndOpenOneAlert() throws Exception {
        String key = registerDevice("POD-1");
        String body = ph(9.8, Instant.now());
        Callable<Integer> attempt = () -> send("POD-1", key, "batch-1", body).andReturn().getResponse().getStatus();

        try (ExecutorService pool = Executors.newFixedThreadPool(5)) {
            var results = pool.invokeAll(IntStream.range(0, 5).mapToObj(i -> attempt).toList());
            int created = 0;
            for (var result : results) {
                assertThat(result.get()).isIn(200, 201);
                created += result.get() == 201 ? 1 : 0;
            }
            assertThat(created).isEqualTo(1);
        }
        assertThat(rows("readings")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT occurrences FROM alerts").query(Integer.class).list()).containsExactly(1);
    }

    @Test
    void readingsAreNewestFirstFilteredAndPaged() throws Exception {
        String key = registerDevice("POD-1");
        Instant now = Instant.now();
        for (int minutesAgo = 3; minutesAgo >= 1; minutesAgo--) {
            send("POD-1", key, null, ph(7 + minutesAgo / 10.0, now.minus(Duration.ofMinutes(minutesAgo))));
        }

        mvc.perform(asAdmin(get("/api/v1/devices/POD-1/readings").param("parameter", "ph").param("size", "2")))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].value").value(7.1))
                .andExpect(jsonPath("$.items[1].value").value(7.2));
        mvc.perform(asAdmin(get("/api/v1/devices/POD-1/readings")
                        .param("from", now.minus(Duration.ofSeconds(150)).toString())
                        .param("to", now.minus(Duration.ofSeconds(90)).toString())))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].value").value(7.2));
        mvc.perform(asAdmin(get("/api/v1/devices/UNKNOWN/readings"))).andExpect(status().isNotFound());
    }

    // Alerts

    @Test
    void breachOpensOneAlertAndRecoveryResolvesIt() throws Exception {
        String key = registerDevice("POD-1");
        Instant now = Instant.now();

        send("POD-1", key, null, ph(9.1, now.minusSeconds(30)));
        send("POD-1", key, null, ph(9.8, now.minusSeconds(20)));
        mvc.perform(asAdmin(get("/api/v1/alerts").param("status", "OPEN").param("severity", "CRITICAL")))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].type").value("THRESHOLD_BREACH"))
                .andExpect(jsonPath("$.items[0].triggerValue").value(9.8))
                .andExpect(jsonPath("$.items[0].occurrences").value(2));
        mvc.perform(asAdmin(get("/api/v1/dashboard/summary"))).andExpect(jsonPath("$.alerting").value(1));

        send("POD-1", key, null, ph(7.2, now.minusSeconds(10)));
        mvc.perform(asAdmin(get("/api/v1/alerts").param("status", "OPEN"))).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void lateReadingIsStoredButDoesNotChangeAlerts() throws Exception {
        String key = registerDevice("POD-1");
        send("POD-1", key, null, ph(7.2, Instant.now()));

        send("POD-1", key, null, ph(9.8, Instant.now().minus(Duration.ofDays(2))))
                .andExpect(jsonPath("$.accepted").value(1));
        assertThat(rows("alerts")).isZero();
    }

    @Test
    void silentDeviceGetsOneOfflineAlertUntilItReportsAgain() throws Exception {
        String key = registerDevice("POD-1");
        lastSeen("POD-1", Duration.ofHours(1));

        assertThat(alertService.openOfflineAlerts()).isEqualTo(1);
        assertThat(alertService.openOfflineAlerts()).isZero();

        send("POD-1", key, null, ph(7.2, Instant.now())).andExpect(status().isCreated());
        mvc.perform(asAdmin(get("/api/v1/alerts").param("type", "DEVICE_OFFLINE")))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].status").value("RESOLVED"));
    }

    // Helpers

    private String login(String email) throws Exception {
        String response = mvc.perform(json(post("/api/v1/auth/login"),
                        "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.accessToken");
    }

    private String registerDevice(String deviceId) throws Exception {
        String response = mvc.perform(asAdmin(json(post("/api/v1/devices"), deviceBody(deviceId))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.apiKey");
    }

    private ResultActions send(String deviceId, String key, String idempotencyKey, String body) throws Exception {
        MockHttpServletRequestBuilder request =
                json(post("/api/v1/devices/" + deviceId + "/telemetry"), body).header("X-Device-Key", key);
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mvc.perform(request);
    }

    private MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + adminToken);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String deviceBody(String deviceId) {
        return "{\"deviceId\":\"%s\",\"name\":\"Loop\",\"site\":\"Lagos\",\"metadata\":{\"model\":\"v2\"}}"
                .formatted(deviceId);
    }

    private static String ph(double value, Instant recordedAt) {
        return "{\"readings\":[{\"parameter\":\"ph\",\"value\":%s,\"unit\":\"pH\",\"recordedAt\":\"%s\"}]}"
                .formatted(value, recordedAt);
    }

    private void lastSeen(String deviceId, Duration ago) {
        jdbc.sql("UPDATE devices SET last_seen_at = now() - make_interval(secs => :seconds) WHERE external_id = :id")
                .param("seconds", ago.toSeconds()).param("id", deviceId).update();
    }

    private long rows(String table) {
        return jdbc.sql("SELECT COUNT(*) FROM " + table).query(Long.class).single();
    }
}
