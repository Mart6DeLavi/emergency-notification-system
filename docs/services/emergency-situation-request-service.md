# emergency-situation-request-service

## Role

Stores incident reports submitted by users and implements the operator review workflow. When an operator confirms a report, the service publishes the event that starts the notification flow.

## Technology

| Item | Value |
|---|---|
| Language | Rust |
| Framework | Axum + Tokio |
| Database | PostgreSQL `Sensa_Emergency_Service` via SQLx |
| Port | `8006` |
| Auth | JWT Bearer |
| Events | Kafka producer `emergency.confirmed` |

## API

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/emergencies` | Create a report |
| `GET` | `/api/v1/emergencies` | List reports (operator view) |
| `GET` | `/api/v1/emergencies/my` | Current user's reports |
| `GET` | `/api/v1/emergencies/{id}` | Report details |
| `PATCH` | `/api/v1/emergencies/{id}/status` | Change status |

Create request:

```json
{
  "title": "Fire near the market",
  "description": "Smoke and flames are visible.",
  "files": [{"fileId": 12, "url": "https://..."}],
  "country": "Poland",
  "city": "Opole",
  "street": "Mikolajczyka",
  "alarm_timestamp": "2026-11-09T17:00:00Z"
}
```

## Status workflow

```text
REPORTED → UNDER_REVIEW → CONFIRMED → BROADCAST
        ↘ REJECTED
```

Only `CONFIRMED` triggers the Kafka event. `BROADCAST` records that the rescue service considers the alert sent.

## Kafka event

Topic `emergency.confirmed`:

```json
{
  "emergency_id": 10,
  "title": "Fire",
  "description": "...",
  "city": "Opole",
  "street": "Mikolajczyka",
  "country": "Poland",
  "template_name": "emergency-alert",
  "template_data": {
    "title": "Fire",
    "description": "...",
    "city": "Opole",
    "street": "Mikolajczyka"
  }
}
```

Field names are snake_case; notification-service maps them with `@JsonProperty`.

## Interactions

- ← API gateway: mobile and panel requests.
- → PostgreSQL: emergency rows and file references.
- → Kafka: `emergency.confirmed` on the transition to `CONFIRMED`.
- No synchronous call to notification-service.
