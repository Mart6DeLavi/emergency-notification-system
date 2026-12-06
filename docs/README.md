# SENSA documentation

SENSA is an emergency-notification platform: citizens report incidents, rescue operators verify them, and alerts are delivered to users in the affected area through in-app, email, SMS and push channels.

## Documents

| Document | Contents |
|---|---|
| [01-project-idea.md](01-project-idea.md) | Problem, idea, goal and scope |
| [02-architecture.md](02-architecture.md) | Services, interactions and architecture diagrams |
| [03-services/README.md](services/README.md) | Index of per-service documents |
| [04-server-and-tests.md](04-server-and-tests.md) | Server specifications, load tests and functional/radius test results |
| [radius/README.md](radius/README.md) | Radius targeting algorithm, test plan and measured accuracy |
| [05-admin-frontend.md](05-admin-frontend.md) | Rescue-panel technologies and structure |
| [06-mobile.md](06-mobile.md) | iOS and Android technologies and features |
| [07-cicd.md](07-cicd.md) | Jenkins CI/CD, Docker and GitHub integration |

## Repository map

| Path | Meaning |
|---|---|
| `api-gateway/` | Rust API gateway |
| `load-balancer-service/` | Rust static service registry and load balancer |
| `rate-limiter-service/` | Rust Redis token-bucket rate limiter |
| `authentication-service/` | Java authentication and JWT service |
| `user-management-service/` | Java WebFlux user-data service (runtime name `user-data-management-service`) |
| `template-service/` | Kotlin MongoDB template service |
| `notification-service/` | Java notification orchestration service |
| `message-delivery-service/` | Rust delivery worker |
| `filesystem-service/` | Kotlin S3 and moderation service |
| `emergency-situation-request-service/` | Rust emergency-report service |
| `test-lab-service/` | Rust k6 load-test and test-mode service |
| `discovery-server/` | Java Eureka discovery server |
| `rescue-panel/` | Nuxt/Vue administrator and operator panel |
| `mobile/ios/` | SwiftUI iOS client |
| `mobile/android/` | Kotlin/Jetpack Compose Android client |
| `docker/` | Caddy, Prometheus, Loki, Grafana and service configuration |
| `jenkins/` | Jenkins agents, shared pipeline scripts and compose file |
| `k8s/` | Optional k3s/Helm deployment slice |

## Core runtime

- Public entry point: **Caddy** with TLS.
- API path: `https://panel.sensanotify.com/api/*` → `api-gateway`.
- Panel: `https://panel.sensanotify.com`.
- Jenkins: `https://jenkins.sensanotify.com`.
- Grafana: `https://grafana.sensanotify.com`.
- The main stack is deployed with **Docker Compose** on a single Contabo Ubuntu server. A k3s/Helm slice exists as an optional demonstration.
