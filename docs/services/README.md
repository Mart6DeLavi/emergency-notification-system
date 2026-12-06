# 3. Service documents

Each document describes one runtime component: its responsibility, APIs, storage, outbound/inbound communication and event contracts.

| Service | Short role |
|---|---|
| [api-gateway](api-gateway.md) | Public API entry point, routing, rate-limit and test-mode headers |
| [load-balancer-service](load-balancer-service.md) | Static service registry and round-robin instance selection |
| [rate-limiter-service](rate-limiter-service.md) | Redis token-bucket rate limiting |
| [authentication-service](authentication-service.md) | Registration, login, JWT and `user.registered` |
| [user-data-management-service](user-data-management-service.md) | Profiles, addresses, notification settings, geocoding and recipient lookup |
| [template-service](template-service.md) | MongoDB templates with Redis cache |
| [notification-service](notification-service.md) | Emergency alerts, operator broadcasts and notification orchestration |
| [message-delivery-service](message-delivery-service.md) | RabbitMQ delivery worker for email, push and SMS |
| [filesystem-service](filesystem-service.md) | S3 uploads, NSFW moderation, file metadata and presigned URLs |
| [emergency-situation-request-service](emergency-situation-request-service.md) | Emergency reports and status workflow |
| [test-lab-service](test-lab-service.md) | k6 load tests, history and runtime test mode |
| [discovery-server](discovery-server.md) | Eureka registry for Spring services |

## Conventions

- REST endpoints are JSON unless explicitly marked as multipart.
- Protected endpoints expect `Authorization: Bearer <JWT>`.
- Health endpoint: `/actuator/health`; Prometheus metrics: `/actuator/prometheus` for Spring services, `/metrics` for Rust services.
- Docker images are named `sensa/<service>:<tag>`; the Compose tag is controlled by `IMAGE_TAG`.
- Rust services read their static configuration from `config.yaml` (`CONFIG_PATH`) where applicable.
