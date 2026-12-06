# 4. Server and test results

## Server

| Property | Value |
|---|---|
| Provider | Contabo VPS |
| OS | Ubuntu 24.04.5 LTS |
| Kernel | 6.8.0-147-generic |
| CPU | 8 vCPU, AMD EPYC, 1 thread/core |
| RAM | 23 GiB |
| Swap | 4 GiB |
| Disk | 290 GB SSD; at inspection 168 GB used, 123 GB free |
| Docker | 29.9.2 |
| Docker Compose | v5.6.1 |
| Public IP | 169.58.188.177 |
| Firewall | ufw: 22/80/443; provider firewall `thesis-fw` |
| Domains | `sensanotify.com`, `panel.sensanotify.com`, `jenkins.sensanotify.com`, `grafana.sensanotify.com` |
| TLS | Caddy + Let's Encrypt |
| Monitoring | Prometheus, Grafana, Loki, Alloy, node-exporter, cAdvisor, DB/Kafka/RabbitMQ exporters |

The main application stack is defined in the root `docker-compose.yml`. Jenkins runs as a separate compose project; its agents share the host Docker socket and deployment is performed over SSH.

## Load tests

The tests were executed by `test-lab-service` with k6 against the internal `http://api-gateway:8007` target. Results are stored in MongoDB and shown in the panel **Test Lab**.

| Scenario | VUs | Duration | Requests | RPS | Success | p50 | p95 |
|---|---:|---:|---:|---:|---:|---:|---:|
| mixed | 10 | 60 s | 211 | 3.31 | 97.16% | 2613 ms | 4199 ms |
| read | 5 | 20 s | 49 | 1.89 | 100% | 2233 ms | 3349 ms |
| read | 3 | 15 s | 249 | 15.69 | 100% | 22 ms | 314 ms |
| mixed | 50 | 180 s | 28,824 | 159.16 | 100% | 75.7 ms | 619.8 ms |
| mixed | 100 | 300 s | 99,169 | 329.82 | 100% | 91.4 ms | 597.9 ms |
| mixed | 150 | 600 s | 230,631 | 383.80 | 100% | 150.2 ms | 833.4 ms |

Peak observed result:

```text
150 virtual users
230,631 requests
383.8 requests/second
100% successful requests
p50 = 150.2 ms
p95 = 833.4 ms
p99 = 833.4 ms
duration = 600 s
```

The `read 3 VU / 15 s` run with 27.8% success was an intermediate run before the test-mode rate-limit bypass. The later run with 100% success is the valid baseline.

### Interpretation

- The stack handled the tested maximum of 150 VUs and ~384 RPS with no failed requests.
- Latency grows with concurrency: p95 rose from ~315 ms at 3 VUs to ~833 ms at 150 VUs.
- These numbers are indicative rather than an external benchmark: k6 runs inside a container on the same 8-vCPU host as the application, so the generator and the system share CPU and memory.
- The test uses the internal gateway; it does not include public internet latency, Caddy TLS overhead, mobile network conditions or the SMTP/SMS providers.

## Radius targeting tests

Target centre: `Opole, Mikolajczyka 14` → `50.6818393, 17.9446008`.

| Targeting mode | Recipients |
|---|---:|
| exact city + street | 6 |
| 0.5 km | 7 |
| 2.5 km | 9 |
| 5 km | 10 |
| 10 km | 10 |

Observed differences:

- `Mikołajczyka` with `ł` is included by the radius path but missed by exact string matching.
- Ozimska and Krakowska enter at 2.5 km.
- Wrocławska enters at 5 km.
- Two test addresses failed geocoding: `NoStreet` and Wrocław/Mikolajczyka.

A real operator broadcast at 2.5 km (`6b14b28b39417042ad6a1736`) selected **9 recipients** and created **13 deliveries**. T5 and T6 received in-app PUSH notifications.

### Radius accuracy notes

- PostGIS returns an exact geodesic distance from the stored centre.
- Accuracy is limited by Nominatim address geocoding, typically tens of metres to ~100 m; some addresses resolve to a street centroid.
- The current centre is derived from city/street, not a manually selected building point.
- Users whose address could not be geocoded are excluded from radius results until a backfill succeeds.
- With no radius or when geocoding fails, the system falls back to exact city/street matching.

## Functional tests

The following end-to-end flows were exercised against the deployed system:

1. registration and login;
2. JWT validation and profile retrieval;
3. profile update and notification settings;
4. incident photo upload, NSFW moderation and file-to-emergency linking;
5. emergency creation, operator status changes and history;
6. template rendering and email broadcast;
7. in-app alert list and detail view;
8. operator broadcast history and per-operator filtering;
9. Test Lab run, history, stop and delete;
10. PostGIS radius targeting and backfill.

Unit/compile checks are part of the Jenkins Quality stage (`gradlew test` / `cargo test`). The user-data service has H2-based context tests; notification-service has unit tests for rendering and recipient propagation.

## Reproducing the load tests

Open the panel → **Test Lab** → choose scenario and VUs/duration, or call:

```text
POST /api/v1/test-lab/runs
```

The gateway bypasses rate limiting while test mode is active. At the end of the run, Test Lab writes the summary and time series to MongoDB and disables test mode if it was enabled by the run.
