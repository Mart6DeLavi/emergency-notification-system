# load-balancer-service

## Role

Provides a small static service registry and returns one instance for a requested service. It lets the Rust gateway route to Java, Kotlin and Rust services without Eureka.

## Technology

| Item | Value |
|---|---|
| Language | Rust |
| Framework | Axum + Tokio |
| Port | `8008` |
| Configuration | `config.yaml` or `CONFIG_PATH` |
| Storage | static YAML registry |
| Health | `GET /actuator/health` |
| Metrics | `GET /metrics` |

## API

### `GET /api/v1/instances/{service}`

Returns the next instance using round-robin.

```json
{
  "service": "notification-service",
  "host": "notification-service",
  "port": 8004
}
```

The registry supports several instances per service:

```yaml
services:
  notification-service:
    - host: notification-service
      port: 8004
    - host: notification-service-2
      port: 8004
```

## Interactions

- Called by `api-gateway` for every proxied request.
- No database, Kafka or RabbitMQ.
- Does not register with Eureka.

## Failure behaviour

If the requested service is unknown or has no instances, the gateway returns `503`.
