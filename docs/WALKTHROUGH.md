# Walkthrough

## Security choices

- **Two kinds of caller, two filter chains.** Users have a JWT, devices have a key. A stolen device key can only submit
  telemetry for that one device.
- **User passwords** are hashed with BCrypt. Login does the same work whether or not the email exists, so timing does not
  reveal accounts.
- **Device keys** are 256 random bits, shown once and stored as a SHA-256 hash. BCrypt slows down guessing of weak
  passwords, but nobody can guess 256 random bits, and a slow hash on every telemetry request would waste CPU.
- **Key lifecycle.** Created at registration, replaced with `POST /devices/{deviceId}/api-key`. The old key stops working
  at once. A lost key cannot be recovered, only replaced.
- **JWTs** last one hour and carry the user id and role. They cannot be revoked early, which is why they are short.
- **Logs** have the method, path, status and request id. Headers, query strings and bodies are never logged.

## What happens to a telemetry request

1. The key filter hashes `X-Device-Key` and finds the device. No match is a 401.
2. The rate limit is checked for that device.
3. The controller checks that the key belongs to the device in the URL.
4. The validator checks every reading and normalises units and values.
5. One transaction then:
   - updates `last_seen_at`, which also locks the device row, so two batches from one device never overlap
   - resolves an open offline alert
   - claims the idempotency key, or returns the stored result if it was already used
   - inserts the readings
   - opens or resolves threshold alerts

## Questions from the brief

**A device retries the same batch five times after a timeout.**
The first request claims the idempotency key in the same transaction that stores the readings. The other four find the key
and get the original result with a 200. If the first is still running, the retry waits on the device row lock and then sees
the finished result. If the first rolled back, the key was never saved, so the retry does the work. Without a key, the
unique constraint on readings still prevents duplicates. A replayed batch still updates `last_seen_at` and resolves any
open offline alert, because the retry proves the device is currently reachable.

**Timestamps hours in the future, or data arriving days late.**
More than 5 minutes ahead is rejected, because one bad clock would otherwise make every later reading look old. Late data up
to 30 days is stored with both `recorded_at` and `received_at`, but does not touch current alerts. `last_seen_at` uses server
time, so a wrong device clock cannot fake its status.

**Millions of readings per day.**
Partition `readings` by month on `recorded_at`. The unique constraint already contains that column, which PostgreSQL
requires, but the primary key would have to become `(id, recorded_at)`. Old partitions can then be detached and archived to
object storage without large deletes. I would add hourly rollups for charts, switch readings to cursor paging, and drop the
total count, since both `OFFSET` and `COUNT(*)` slow down as data grows. After that, put a queue in front of the database.

**Reliable offline alerts without duplicates or false positives.**
A partial unique index allows one open offline alert per device, so two schedulers cannot create two. The check locks each
device row and PostgreSQL re-checks `last_seen_at` under that lock, so a device that reports at that moment is not flagged.
STALE sits between online and offline, so a short gap does not alert. After a restart the check waits before its first run.
What is missing: if the network in front of the API fails while the API stays up, every device would look offline. In
production I would hold back alerts when a large share of devices goes silent at once.

**Telemetry commits but alert creation fails.**
That cannot happen here, because they share one transaction. The device gets an error and retries, and nothing is lost. The
cost is that a bug in alerting would block ingestion. At a larger scale I would write an outbox row in the telemetry
transaction and let a worker create alerts from it with retries. The unique index already makes that worker safe to repeat.

## First changes for production

1. Move to a supported Spring Boot 4.x release, since free support for 3.5 ended in June 2026.
2. Keep secrets in a secret manager, and use a database user that cannot change the schema.
3. Terminate TLS in front of the API and limit request body size there.
4. Move rate limits to the gateway or Redis. They are in memory now, so each instance counts on its own. Behind a proxy the
   login limit also needs the real client IP.
5. Allow two active keys per device during rotation, so a device is never locked out while it switches.
6. Quarantine invalid readings instead of rejecting the whole batch.
7. Let operators edit thresholds per device through the API, and add a margin before resolving so values near the limit do
   not open and close alerts repeatedly.
8. Delete old `telemetry_batches` rows after a few days.
9. Add metrics for ingestion rate, rejected batches and open alerts, and send alerts somewhere people will see them.
