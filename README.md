# POD IoT Platform API

A backend for connected devices. Devices send readings like pH and temperature, and dashboard users can check devices, readings and alerts.

Built with Java 21, Spring Boot 3.5, PostgreSQL 16, Flyway and Docker Compose.

- [docs/WALKTHROUGH.md](docs/WALKTHROUGH.md): security, failure handling and production next steps
- [postman/](postman/pod-iot-platform.postman_collection.json): ready-to-run demo

## Run it

You need Docker.

```bash
cp .env.example .env
# Fill in DB_PASSWORD, JWT_SECRET, ADMIN_EMAIL and ADMIN_PASSWORD
docker compose up --build
```

- API: `http://localhost:8080`
- Health check: `curl localhost:8080/actuator/health`

On first start, the database tables are created, three demo devices are loaded, and the admin user is created from `.env`.

To reset everything:

```bash
docker compose down -v
```

## Tests

```bash
mvn test
```

Docker must be running because integration tests use a real PostgreSQL database.

Tests cover login/security, duplicate devices, invalid readings, retries, late readings, pagination, and alerts opening/resolving.

## Demo flow

Import the Postman collection, set `adminEmail` and `adminPassword`, then run the **Demo** folder in order:

1. Log in as admin
2. Register a device and save its API key — it is shown only once
3. Send telemetry with a high pH value
4. Send the same telemetry again to see duplicate protection
5. View readings, open alerts and dashboard summary

## Why Java / Spring Boot?

The brief preferred Node or FastAPI. I chose Spring Boot because it is the stack I use in production, so I can explain and defend every decision.

It also fits this task well:

- Strong typing helps catch bad device data early
- Database transactions keep readings and alerts consistent
- Spring Security cleanly separates dashboard users from devices

Trade-off: slower startup and more memory than a small Node service. The API design itself is language-independent.

## API summary

| Route | Who | Purpose |
|---|---|---|
| `POST /api/v1/auth/login` | anyone | Get a JWT |
| `POST /api/v1/auth/register` | anyone | Create a read-only viewer |
| `POST /api/v1/devices` | admin | Register device, returns API key once |
| `GET /api/v1/devices` | user | List devices |
| `GET /api/v1/devices/{deviceId}` | user | Device details and status |
| `POST /api/v1/devices/{deviceId}/telemetry` | device | Send 1-100 readings |
| `GET /api/v1/devices/{deviceId}/readings` | user | View readings, newest first |
| `GET /api/v1/alerts` | user | View alerts |
| `GET /api/v1/dashboard/summary` | user | Total, online, stale, offline and alerting counts |

- Dashboard users send: `Authorization: Bearer <token>`
- Devices send: `X-Device-Key: <key>`
- They cannot be used in place of each other.

### Example telemetry

```json
{
  "readings": [
    {
      "parameter": "ph",
      "value": 7.2,
      "unit": "pH",
      "recordedAt": "2026-12-23T06:30:00Z"
    }
  ]
}
```

Supported parameters: `ph`, `temperature`, `turbidity`, `dissolved_oxygen`, `conductivity`.

Invalid values, wrong units and unrealistic timestamps are rejected with a clear error message.

## Key design decisions

- **Device status:** based on when the server last received telemetry. Within 5 minutes = online, within 15 minutes = stale, after that = offline.
- **Duplicate protection:** retries with the same idempotency key return the first result instead of saving readings twice. The database also blocks duplicate readings.
- **Alerts:** created for unsafe values or offline devices. Repeated problems update the same open alert instead of creating many duplicates.
- **Late readings:** accepted as history if not too old, but they do not trigger new alerts.
- **Security:** passwords are hashed with BCrypt. Device API keys are shown once and only their hash is stored.
- **Self-registration:** only creates a read-only viewer, so strangers cannot create devices.

## Failure handling

- If saving telemetry fails halfway, everything rolls back and the device can safely retry.
- The app will not start without required secrets.
- Offline checks wait briefly after startup so devices have time to report before being marked offline.

## Environment variables

Required in `.env`:

- `DB_PASSWORD`
- `JWT_SECRET` - at least 32 characters
- `ADMIN_EMAIL`
- `ADMIN_PASSWORD`

See `.env.example` for optional settings.

## Licence

Submitted for evaluation only. See [LICENSE](LICENSE).
