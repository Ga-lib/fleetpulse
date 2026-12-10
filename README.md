# FleetPulse

**Multi-tenant device health monitoring and incident management.**

Companies register their field devices (vending machines, ticket kiosks, cash recyclers, sensors) on one
shared platform. Every device sends a heartbeat. When a device goes silent or reports a fault code,
FleetPulse opens an incident, assigns it to the on-call engineer and, if nobody acknowledges it in time,
escalates it to the shift supervisor and then the operations manager. A device that recovers closes its own
incident. Each company sees and acts on only its own fleet.

![Operations console: fleet status, incident queue with escalation countdowns](docs/img/dashboard.jpg)

## Highlights

- **Multi-tenant by design.** Every row carries its tenant, every operator query is scoped to the signed-in
  operator's company, and another company's device or incident answers `404` (not `403`), so IDs leak
  nothing. Isolation has its own tests.
- **24/7 incident lifecycle.** OPEN → ACKNOWLEDGED → RESOLVED with a full timeline. Severity drives the
  acknowledgement deadline (P1 2 min, P2 5 min, P3 15 min). Missed deadlines escalate L1 → L2 → L3.
  Duplicate alerts are suppressed: one active incident per device and problem.
- **Self-healing.** A healthy heartbeat after an outage or a fault resolves the incident automatically and
  records it on the timeline.
- **Separate credentials for people and machines.** Operators sign in with HTTP Basic against a users table
  (bcrypt). Devices use their own random token, shown once at registration and stored only as a SHA-256
  hash, compared in constant time.
- **Deterministic time.** All time comes from one clock bean. Tests replace it, move time forward and run the
  watchdog sweep directly, so outages and escalations are tested exactly, without sleeps.
- **Operations-ready.** RFC 9457 problem responses with stable error codes, Bean Validation, optimistic
  locking, Flyway migrations, health checks, Prometheus metrics (heartbeats, incidents opened, escalations),
  OpenAPI docs, and a live console that refreshes every 3 seconds.

## Live demo

**<https://fleetpulse-vqne.onrender.com>** · API docs: <https://fleetpulse-vqne.onrender.com/q/swagger-ui>

It runs on a free hosting plan: after 15 minutes without visitors it sleeps, so the first request takes about a
minute to wake it, and the in-memory demo data starts fresh each time (the first incidents appear within a minute).

The demo runs two companies with a simulated fleet that sends real heartbeats and now and then goes silent or
reports faults (cash jams, low stock, tamper alarms), so the queue fills and escalates on its own.

| Company | Sign in | Fleet |
|---|---|---|
| Bengal Vending Co. | `bengal.ops` / `ops-secret` | 8 vending machines and cash recyclers in Dhaka, Chattogram and Sylhet |
| Metro Kiosk Systems | `metro.ops` / `ops-secret` | 6 ticket and information kiosks at Dhaka Metro Rail stations |

The sign-in page has one-click buttons for both. Sign in as one, then the other: neither can see the other's devices.

## How it works

```mermaid
flowchart TD
    D["Device"] -->|"heartbeat + X-Device-Token<br/>optional errorCode, temperature"| H{"HeartbeatService"}
    H -->|"healthy"| ON["ONLINE"]
    H -->|"fault code"| DG["DEGRADED<br/>DEVICE_FAULT incident<br/>severity from fault catalogue"]
    W["Watchdog sweep<br/>every 10 s"] -->|"silent for 3 intervals"| OFF["OFFLINE<br/>HEARTBEAT_MISSED incident<br/>P1 if critical, else P2"]
    DG --> I["Incident OPEN<br/>assigned to L1 on-call"]
    OFF --> I
    I -->|"not acknowledged in time"| E["Escalate<br/>L1 → L2 supervisor → L3 manager"]
    E -.->|"still OPEN"| I
    I -->|"operator acknowledges<br/>own company only"| AK["ACKNOWLEDGED<br/>escalation stops"]
    AK -->|"resolve with a note"| RS["RESOLVED<br/>every step on the timeline"]
    ON -.->|"device recovered:<br/>auto-resolve"| RS
```

![Incident timeline: opened, escalated to L2, acknowledged with a dispatch note](docs/img/incident-timeline.jpg)

Fault catalogue (excerpt):

| Code | Meaning | Severity |
|---|---|---|
| `TAMPER` | Tamper alarm | P1 |
| `POWER_BACKUP` | Mains power lost, running on backup battery | P1 |
| `CASH_JAM` | Cash or coin mechanism jammed | P2 |
| `DOOR_OPEN` | Service door open | P2 |
| `TEMP_HIGH` | Temperature above the safe limit | P2 |
| `STOCK_LOW` | Stock or cash running low | P3 |

Unknown codes are treated as P2 so nothing is silently ignored.

## Architecture

```mermaid
flowchart LR
    DV[Devices] -->|X-Device-Token| IN[Ingest API]
    OP[Operations console / Swagger] -->|HTTP Basic, bcrypt| API[Operator API<br/>tenant-scoped]
    IN --> SV[Services<br/>heartbeats · incidents · escalation]
    API --> SV
    WD[Watchdog<br/>Quarkus Scheduler] --> SV
    SV --> PN[Hibernate Panache]
    PN --> DB[(PostgreSQL / H2<br/>Flyway migrations)]
```

```mermaid
erDiagram
    TENANTS ||--o{ APP_USERS : employs
    TENANTS ||--o{ DEVICES : owns
    DEVICES ||--o{ INCIDENTS : raises
    INCIDENTS ||--o{ INCIDENT_EVENTS : "timeline"
    DEVICES {
        string status "PENDING | ONLINE | DEGRADED | OFFLINE"
        string token_hash "SHA-256 of the device token"
    }
    INCIDENTS {
        string severity "P1 | P2 | P3"
        string status "OPEN | ACKNOWLEDGED | RESOLVED"
        int escalation_level "1-3"
    }
```

Every table that holds company data carries its tenant, and every operator query filters on it.

## Tenant isolation

![The second company sees only its own metro station kiosks; its critical kiosk outage has escalated to L3](docs/img/tenant-metro.jpg)

## API

![OpenAPI documentation](docs/img/api-docs.jpg)

| Method | Path | Who | Purpose |
|---|---|---|---|
| POST | `/ingest/v1/devices/{id}/heartbeat` | device (`X-Device-Token`) | Heartbeat, optional fault code and temperature |
| POST | `/api/v1/devices` | operator | Register a device; returns its token once |
| GET | `/api/v1/devices?status=` | operator | Your devices |
| GET | `/api/v1/devices/{id}` | operator | One device |
| GET | `/api/v1/incidents?status=&active=` | operator | Your incidents (default: active, most urgent first) |
| GET | `/api/v1/incidents/{id}` | operator | Incident with its timeline |
| POST | `/api/v1/incidents/{id}/acknowledge` | operator | Take ownership, stop escalation (optional note) |
| POST | `/api/v1/incidents/{id}/resolve` | operator | Close with an optional note |
| GET | `/api/v1/overview` | operator | Fleet status, active incidents by severity, MTTA, MTTR |
| GET | `/api/v1/me` | operator | Signed-in operator and company |

Operations: `/q/health`, `/q/metrics` (Prometheus), `/q/swagger-ui`.
Errors use RFC 9457 problem details with a stable `code`, for example `VALIDATION_FAILED` (with a per-field
`errors` map), `DUPLICATE_DEVICE`, `INVALID_TRANSITION`, `INVALID_DEVICE_TOKEN`, `MALFORMED_JSON`, `NOT_FOUND`.

Try it with curl against a local run:

```bash
# register a device (the token is shown only in this response)
curl -u bengal.ops:ops-secret -H 'Content-Type: application/json' \
  -d '{"externalId":"VM-TEST-1","name":"Test machine","kind":"VENDING","location":"Lab","critical":false,"heartbeatIntervalSec":30}' \
  http://localhost:8080/api/v1/devices

# send a heartbeat with a fault code
curl -H 'Content-Type: application/json' -H "X-Device-Token: <token>" \
  -d '{"errorCode":"CASH_JAM","temperatureC":6.2}' \
  http://localhost:8080/ingest/v1/devices/<id>/heartbeat
```

## Tech stack

Java 17 · Quarkus 3.15 (RESTEasy Reactive, Hibernate ORM with Panache, Hibernate Validator, Security JPA,
Scheduler, SmallRye OpenAPI / Health, Micrometer) · PostgreSQL (H2 in PostgreSQL mode for dev, tests and the
demo) · Flyway · JUnit 5 + RestAssured · vanilla HTML/CSS/JS console

## Run it

Requirements: JDK 17+ and Maven 3.9+. No database or Docker needed for dev and tests.

```bash
mvn quarkus:dev
```

Open <http://localhost:8080> and sign in with one of the demo companies. API docs:
<http://localhost:8080/q/swagger-ui>.

Docker (in-memory database, port from `PORT`):

```bash
docker build -t fleetpulse .
docker run -p 8080:8080 fleetpulse
```

The production profile (`mvn package`, then run the jar) uses PostgreSQL (`DB_URL`, `DB_USER`, `DB_PASSWORD`)
and turns the demo fleet off. Timings are configuration: `fleetpulse.missed-beats`,
`fleetpulse.ack-timeout.p1|p2|p3`, `fleetpulse.sweep-every`.

## Tests

```bash
mvn test
```

17 tests: device registration and one-time tokens, token checks, outage detection at the exact threshold,
duplicate suppression, self-healing, P1 for critical devices, fault-code severities, the full escalation
ladder, acknowledge and resolve rules (including invalid transitions), response-time metrics, tenant
isolation (read, list, acknowledge and resolve across companies), authentication, and input validation.

## Project layout

```
src/main/java/dev/galib/fleetpulse/
├── tenant/     companies, operator accounts (bcrypt), current operator
├── device/     registration, device tokens, heartbeat ingest, fault catalogue
├── incident/   incidents, timeline, escalation policy
├── monitor/    watchdog sweep (offline detection + escalation) and its schedule
├── overview/   dashboard numbers (fleet status, MTTA, MTTR)
├── demo/       simulated fleet for the demo
└── common/     RFC 9457 errors, clock, validation
src/main/resources/
├── db/migration/          Flyway SQL (schema + demo companies, users, devices)
└── META-INF/resources/    operations console
```

See [`docs/decisions.md`](docs/decisions.md) for the main design choices and
[`docs/known-issues.md`](docs/known-issues.md) for current limits.

## Author

Wakib · [github.com/Ga-lib](https://github.com/Ga-lib)
