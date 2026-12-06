# api-gateway

## Role

Single public API entry point for the panel and mobile clients. It decides which internal service receives a request, applies rate limiting, asks the load balancer for an instance and forwards the request without changing the business payload.

It does **not** validate JWTs or contain business logic. The `Authorization` header is passed through to the target service.

## Technology

| Item | Value |
|---|---|
| Language | Rust |
| Framework | Axum + Tokio |
| HTTP client | shared `reqwest::Client` with connection pooling |
| Port | `8007` |
| Configuration | `config.yaml` or `CONFIG_PATH` |
| Storage | none |
| Health | `GET /actuator/health` |
| Metrics | `GET /metrics` |

## Public routes

| Prefix | Target service |
|---|---|
| `/api/v1/auth` | `authentication-service` |
| `/api/v1/users` | `user-data-management-service` |
| `/api/v1/templates` | `template-service` |
| `/api/v1/notifications` | `notification-service` |
| `/api/v1/emergencies` | `emergency-situation-request-service` |
| `/api/v1/files` | `filesystem-service` |
| `/api/v1/test-lab` | `test-lab-service` |

The longest matching prefix wins.

## Request pipeline

```text
incoming request
  → Caddy (TLS)
  → route lookup
  → test-mode state lookup (cached ~1 s)
  → rate limit check (skipped in test mode)
  → load-balancer instance lookup
  → transparent HTTP proxy to the instance
```

- `POST {rate-limiter}/api/v1/check` with `{clientIp, service}`; `allowed=false` → `429`.
- `GET {load-balancer}/api/v1/instances/{service}`; no instance → `503`.
- In test mode the gateway adds `X-Sensa-Test-Mode: true` and `X-Sensa-Test-Run: <id>`.
- Multipart bodies are streamed; requests without a body are sent with an empty body (not chunked).
- CORS is configured from `cors.allowed_origins`.

## Data and protocols

- Inbound: HTTP/JSON and `multipart/form-data`.
- Outbound: HTTP to rate limiter, load balancer, test-lab state and the selected service.
- No database, no Kafka, no RabbitMQ.

## Failure behaviour

| Failure | Result |
|---|---|
| Rate limit exceeded | `429 Too Many Requests` |
| No service instance | `503 Service Unavailable` |
| Upstream timeout/error | `502/503` with an error body |
| Test mode request | Rate limit bypassed; test headers added |
