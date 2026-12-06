# message-delivery-service

## Role

Consumes the `notification.delivery` queue and performs the actual channel send. It is deliberately separate from notification-service so that delivery failures and provider credentials do not affect alert creation.

## Technology

| Item | Value |
|---|---|
| Language | Rust |
| Framework | Tokio + Lapin |
| Port | `8005` |
| Queue | RabbitMQ `notification.delivery` |
| Email | SMTP via `lettre` (Brevo) |
| Push | FCM HTTP API integration point |
| SMS | AWS SNS integration point |
| Health | `GET /actuator/health` |
| Metrics | `GET /metrics` |

## Queue contract

```json
{
  "userId": "uuid",
  "email": "user@example.com",
  "phoneNumber": "+48...",
  "deviceToken": "...",
  "channel": "EMAIL",
  "title": "Fire alert",
  "content": "html or text"
}
```

`channel` is `PUSH`, `EMAIL` or `SMS`.

## Delivery behaviour

- **PUSH**: requires `deviceToken`; sends to FCM when configured, otherwise logs a fallback.
- **EMAIL**: requires `email` and SMTP configuration; sends HTML through `lettre`. SMTP port 465 uses implicit TLS; 587 uses STARTTLS.
- **SMS**: requires `phoneNumber` and AWS credentials/region; sends through AWS SNS when configured.
- Missing channel data is skipped without crashing the consumer.
- Delivery errors are logged; there is currently no retry/DLQ policy.

## Interactions

- ← RabbitMQ: `notification.delivery`.
- → Brevo/SMTP: email.
- → FCM: push.
- → AWS SNS: SMS.
- No database and no synchronous service calls.

## Operational notes

- The queue is declared durable and consumed with the tag `message-delivery-service`.
- The health server binds on `SERVER_PORT`.
- SMS and push are integration points; Brevo email is the working channel in the prototype.
