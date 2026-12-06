# notification-service

## Role

Orchestrates alerts. It consumes confirmed emergencies from Kafka, renders the appropriate template, resolves recipients, stores in-app notifications and publishes delivery jobs to RabbitMQ. It also handles operator-authored broadcasts and their history.

## Technology

| Item | Value |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot |
| Port | `8004` |
| Database | MongoDB `Sensa_Notification_Service` |
| Cache | Redis (`notifications`) |
| Events | Kafka consumer `emergency.confirmed` |
| Queue | RabbitMQ `notification.delivery` |
| Clients | template-service, user-data-management-service |

## API

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/notifications` | Create a notification |
| `POST` | `/api/v1/notifications/broadcast` | Operator broadcast |
| `GET` | `/api/v1/notifications/broadcasts` | Operator broadcast history |
| `GET` | `/api/v1/notifications` | Current user notifications |
| `GET` | `/api/v1/notifications/{id}` | Notification details |
| `DELETE` | `/api/v1/notifications/{id}` | Delete notification |

`BroadcastRequest`:

```json
{
  "title": "Fire alert",
  "message": "Avoid the area.",
  "alertType": "FIRE",
  "audience": "LOCATION",
  "city": "Opole",
  "street": "Mikolajczyka",
  "radiusKm": 2.5
}
```

`audience` can be `ALL` or `LOCATION`; radius is optional.

## Confirmed-emergency flow

1. Consume `emergency.confirmed`:

```json
{
  "emergency_id": 1,
  "title": "Fire",
  "description": "...",
  "city": "Opole",
  "street": "Mikolajczyka",
  "country": "Poland",
  "template_name": "emergency-alert",
  "template_data": {"title": "...", "description": "...", "city": "...", "street": "..."}
}
```

2. Fetch `emergency-alert` from template-service.
3. Replace `{{placeholders}}` with `template_data`; convert `\n` to `<br>` for delivery content.
4. Resolve recipients via `/nearby` when a radius is present, otherwise `/location` or `/recipients`.
5. Save one `Notification` per recipient in MongoDB.
6. For each enabled channel (PUSH/EMAIL/SMS), publish a `NotificationDeliveryEvent` to RabbitMQ.

## Delivery event

```json
{
  "userId": "uuid",
  "email": "user@example.com",
  "phoneNumber": "+48...",
  "deviceToken": "...",
  "channel": "EMAIL",
  "title": "Fire alert",
  "content": "<html>...</html>"
}
```

## Operator broadcasts

The service stores an `OperatorBroadcast` document with alert type, audience, area, radius, recipients, deliveries, filtered/errors, delivery timeline, operator id and status. `GET /broadcasts` returns only the current operator's history.

## Test mode

When the gateway forwards `X-Sensa-Test-Mode: true`, the service still resolves recipients and counts deliveries but does not persist notifications or publish to RabbitMQ.

## Interactions

- ← Kafka: `emergency.confirmed`.
- ← API gateway: panel/mobile endpoints.
- → template-service: template lookup.
- → user-data-service: recipient/radius lookup.
- → MongoDB: notifications and broadcast history.
- → RabbitMQ: delivery queue.
- → Redis: notification cache.
