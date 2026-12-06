# test-lab-service

## Role

Runs k6 load tests against the API gateway and stores their results. It also owns the runtime **test mode** flag used by the panel to suppress real notifications and S3 uploads while testing.

## Technology

| Item | Value |
|---|---|
| Language | Rust |
| Framework | Axum + Tokio |
| Port | `8010` |
| Database | MongoDB `Sensa_Test_Lab_Service` |
| Load generator | k6 |
| State | `test_mode` document + `test_runs` collection |
| Auth | JWT for run/settings endpoints |

## API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/v1/test-lab/state` | Public test-mode state |
| `GET/PATCH` | `/api/v1/test-lab/settings` | Toggle test mode / TTL |
| `GET` | `/api/v1/test-lab/summary` | Peak VUs, peak RPS, last success/duration |
| `POST` | `/api/v1/test-lab/runs` | Start a run |
| `GET` | `/api/v1/test-lab/runs` | Run history, filters, limit |
| `GET` | `/api/v1/test-lab/runs/{id}` | Run details and series |
| `POST` | `/api/v1/test-lab/runs/{id}/stop` | Stop a running k6 process |
| `DELETE` | `/api/v1/test-lab/runs/{id}` | Delete a run |
| `POST` | `/api/v1/test-lab/cleanup` | Clean up test data |

Start request:

```json
{
  "scenario": "mixed",
  "vus": 50,
  "durationSec": 180,
  "rampUpSec": 0
}
```

Scenarios: `read`, `broadcast`, `mixed`.

## Test mode

When enabled, the gateway adds test headers to business requests. Notification-service still resolves recipients and counts deliveries but does not persist or publish; filesystem-service skips S3 and returns test file ids; the gateway bypasses rate limiting. Test mode has a TTL so a forgotten flag expires.

## Results

Each run stores scenario, status, VUs, duration, target, total requests, RPS, success rate, 2xx/3xx/4xx/5xx counts, p50/p95/p99, per-endpoint statistics, time series and test-mode metadata.

## Interactions

- ← API gateway: panel Test Lab requests.
- → k6: executes the load script against the internal gateway.
- → MongoDB: test-run history and test-mode state.
- → API gateway/business services: test headers via the gateway.
- No Kafka or RabbitMQ.
