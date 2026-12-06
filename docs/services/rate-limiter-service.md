# rate-limiter-service

## Role

Protects internal services from traffic bursts and abusive clients using a token-bucket algorithm.

## Technology

| Item | Value |
|---|---|
| Language | Rust |
| Framework | Axum + Tokio |
| Port | `8009` |
| Storage | Redis; in-memory fallback |
| Configuration | `config.yaml` or `CONFIG_PATH` |
| Health | `GET /actuator/health` |
| Metrics | `GET /metrics` |

## API

### `POST /api/v1/check`

Request:

```json
{
  "clientIp": "203.0.113.10",
  "service": "notification-service"
}
```

Response:

```json
{
  "allowed": true,
  "remaining": 17
}
```

If the token bucket is empty:

```json
{
  "allowed": false,
  "remaining": 0
}
```

## Configuration

```yaml
limits:
  notification-service:
    capacity: 20
    refill_per_second: 2.0
  authentication-service:
    capacity: 10
    refill_per_second: 1.0
```

Unknown services use a default limit.

## Interactions

- Called synchronously by `api-gateway`.
- Reads and writes token buckets in Redis.
- If Redis is unavailable, it continues with an in-memory fallback so the gateway is not completely blocked.

## Notes

- Test-mode requests bypass rate limiting at the gateway.
- The response does not include a `Retry-After` header by default.
