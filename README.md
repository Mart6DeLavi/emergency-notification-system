# SENSA — Emergency Notification System

SENSA is an emergency-reporting and geotargeted alerting platform. Citizens report incidents with photos/videos and a location; rescue operators verify the report in a web panel; confirmed events are broadcast to users in the affected area through in-app, email, SMS and push channels.

## Documentation

The full project documentation is in [`docs/`](docs/README.md):

| Document | Contents |
|---|---|
| [Project idea and goal](docs/01-project-idea.md) | Problem, scope and goals |
| [Architecture](docs/02-architecture.md) | Services, diagrams and communication flows |
| [Service documents](docs/services/README.md) | One document per microservice |
| [Server and tests](docs/04-server-and-tests.md) | Server specs, load tests and measurements |
| [Admin frontend](docs/05-admin-frontend.md) | Nuxt/Vue operator panel |
| [Mobile](docs/06-mobile.md) | iOS and Android clients |
| [CI/CD](docs/07-cicd.md) | Jenkins, Docker and GitHub integration |
| [Radius targeting](docs/radius/README.md) | PostGIS/Nominatim algorithm and accuracy tests |

## Architecture at a glance

```text
Mobile apps / rescue panel
           │
           ▼
      Caddy (TLS)
           │
           ▼
     api-gateway (Rust)
       │           │
       ▼           ▼
 rate-limiter   load-balancer
 (Redis)         (static registry)
                   │
   ┌───────────────┼───────────────────────────────┐
   ▼               ▼               ▼               ▼
authentication  user-data       template        notification
   │           (PostGIS)       (MongoDB)       (MongoDB)
   │               ▲               ▲               │
   └── Kafka ──────┘               └───────────────┘
       user.registered             emergency.confirmed
                                           │
                                           ▼
                                    RabbitMQ delivery
                                           │
                                           ▼
                                  message-delivery (Rust)
                                  email / push / SMS
```

Other components:

- `filesystem-service` — S3 uploads, NSFW moderation, presigned URLs;
- `emergency-situation-request-service` — incident reports and status workflow;
- `test-lab-service` — k6 load tests and runtime test mode;
- `discovery-server` — Eureka for the Spring services;
- `rescue-panel` — Nuxt 4 operator interface;
- `mobile/ios`, `mobile/android` — native clients.

## Technology stack

- **Backend:** Java 21 / Spring Boot, Kotlin / Spring Boot, Rust / Axum, PostgreSQL + PostGIS, MongoDB, Redis, Kafka, RabbitMQ, Amazon S3.
- **Frontend:** Nuxt 4, Vue 3, TypeScript, Pinia, PrimeVue, Leaflet.
- **Mobile:** SwiftUI (iOS 17) and Kotlin/Jetpack Compose (Android).
- **Infrastructure:** Docker Compose, Caddy, Jenkins, Prometheus, Grafana, Loki, optional k3s/Helm.
- **Moderation:** DJL + ONNX NSFW model.
- **Geocoding:** Nominatim with cached results.

## Quick start

```bash
cp .env.example .env
# fill POSTGRES_PASSWORD, JWT_USER_SECRET, RABBITMQ_PASSWORD,
# AWS_*, S3_BUCKET and, optionally, SMTP_*/FCM_*
docker network create sensa-proxy
docker compose up -d --build
```

Public endpoints:

- panel: `https://panel.sensanotify.com`
- API: `https://panel.sensanotify.com/api/*`
- Jenkins: `https://jenkins.sensanotify.com`
- Grafana: `https://grafana.sensanotify.com`

Local development:

```bash
cd rescue-panel
npm install
npm run dev          # http://localhost:3000
```

## Tests

Functional checks and k6 load tests are run from the panel **Test Lab**. The recorded peak result on the 8-vCPU server was:

```text
150 VU · 230,631 requests · 383.8 RPS · 100% success · p95 833.4 ms
```

See [server and tests](docs/04-server-and-tests.md) for the full table and methodology.

## CI/CD

Push to `master` → GitHub webhook → Jenkins `sensa` pipeline:

1. Quality (tests);
2. Build (artifact + Docker image);
3. Security (Trivy OS gate, application report);
4. Deploy (optional registry push);

then one **Rollout** stage performs an SSH `git reset --hard origin/master` and `docker compose up -d` on the deployment host. See [CI/CD](docs/07-cicd.md).

## Repository layout

```text
api-gateway/                  Rust API gateway
load-balancer-service/         Rust static load balancer
rate-limiter-service/          Rust Redis rate limiter
authentication-service/        Java authentication/JWT
user-management-service/       Java WebFlux user data (runtime name user-data-management-service)
template-service/              Kotlin template service
notification-service/          Java notification orchestrator
message-delivery-service/      Rust delivery worker
filesystem-service/            Kotlin S3 + moderation
emergency-situation-request-service/  Rust emergency service
test-lab-service/              Rust k6/test-mode service
discovery-server/              Eureka
rescue-panel/                  Nuxt operator panel
mobile/ios/                    SwiftUI app
mobile/android/                Kotlin/Compose app
docker/                        Caddy/Prometheus/Loki/Grafana config
jenkins/                       Jenkins agents and shared pipeline
k8s/                           Optional k3s/Helm slice
```

## Status and limitations

- PostGIS radius targeting is implemented and deployed; the feature branch is not merged into `master`.
- Email delivery uses Brevo SMTP; push and SMS are integration points, not fully configured production channels.
- iOS is tested via a Codemagic simulator build; Android via a debug APK/emulator. There is no TestFlight or Play Store release.
- The panel still uses a mix of custom CSS and Tailwind; a full Tailwind migration is pending.
- Jenkins builds and deploys `master`; manual deployment is used for branches that are not merged.
