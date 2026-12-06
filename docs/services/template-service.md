# template-service

## Role

Stores notification and email templates. It is the source of text used by the notification service when an emergency is confirmed or an operator broadcast is sent.

## Technology

| Item | Value |
|---|---|
| Language | Kotlin 2.0 |
| Framework | Spring Boot |
| Port | `8003` |
| Database | MongoDB `Sensa_Template_Service` |
| Cache | Redis (`templates` cache) |
| Auth | JWT Bearer |

## API

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/templates` | Create template |
| `GET` | `/api/v1/templates` | List templates |
| `GET` | `/api/v1/templates/{templateName}` | Get by name |
| `GET` | `/api/v1/templates/channel/{channel}` | Filter by `EMAIL`, `PUSH`, `SMS` |
| `PATCH` | `/api/v1/templates/{templateName}` | Update |
| `DELETE` | `/api/v1/templates/{templateName}` | Delete |

A template contains `templateName`, `description`, `channel`, `content`, `createdBy`, timestamps.

The built-in template used for confirmed emergencies is:

```text
emergency-alert
```

Its content contains placeholders such as `{{title}}`, `{{description}}`, `{{city}}` and `{{street}}`.

## Interactions

- ← Notification service: `GET /api/v1/templates/{name}` with a service JWT.
- → MongoDB: template documents.
- → Redis: cached template reads.
- No Kafka, RabbitMQ or S3.

## Notes

The service stores text only. Rendering and placeholder replacement happen in the notification service.
