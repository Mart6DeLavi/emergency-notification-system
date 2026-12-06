# 2. Microservices and architecture

## High-level architecture

```mermaid
flowchart LR
    U[Mobile users<br/>iOS / Android] --> C[Caddy<br/>TLS / reverse proxy]
    P[Rescue panel<br/>Nuxt / Vue] --> C
    C -->|/api/*| G[api-gateway<br/>Rust :8007]
    C -->|/| P
    G --> RL[rate-limiter-service<br/>Rust :8009]
    RL --> R[(Redis)]
    G --> LB[load-balancer-service<br/>Rust :8008]
    LB --> S1[Authentication<br/>Java :8001]
    LB --> S2[User data<br/>Java :8000]
    LB --> S3[Template<br/>Kotlin :8003]
    LB --> S4[Notification<br/>Java :8004]
    LB --> S5[Emergency<br/>Rust :8006]
    LB --> S6[Filesystem<br/>Kotlin :8002]
    LB --> S7[Test Lab<br/>Rust :8010]

    S1 --> PG[(PostgreSQL)]
    S2 --> PG
    S2 --> GIS[(PostGIS)]
    S3 --> M[(MongoDB)]
    S3 --> R
    S4 --> M
    S4 --> R
    S5 --> PG
    S6 --> PG
    S6 --> S3S[(Amazon S3)]
    S7 --> M

    S1 -.->|user.registered| K[(Kafka)]
    K -.->|user.registered| S2
    S5 -.->|emergency.confirmed| K
    K -.->|emergency.confirmed| S4
    S6 -.->|file.moderated| K
    S4 -.->|notification.delivery| Q[(RabbitMQ)]
    Q -.->|notification.delivery| D[message-delivery<br/>Rust :8005]
    D --> EMAIL[Brevo SMTP]
    D --> PUSH[FCM]
    D --> SMS[AWS SNS]
    S2 --> NOM[Nominatim<br/>geocoding]
    S4 --> S3
    S4 --> S2
```

`Caddy` is the only public entry point. All application and infrastructure ports are bound to the host loopback (or a private address), except HTTP/HTTPS.

## Service catalog

| Service | Language / stack | Port | Storage | Main responsibility |
|---|---|---:|---|---|
| `api-gateway` | Rust, Axum | 8007 | — | Routes API requests, adds test-mode headers, applies rate limiting and service discovery |
| `load-balancer-service` | Rust, Axum | 8008 | YAML registry | Returns a service instance using round-robin |
| `rate-limiter-service` | Rust, Axum + Redis | 8009 | Redis / memory fallback | Token-bucket limits per client IP and service |
| `authentication-service` | Java, Spring Boot | 8001 | PostgreSQL | Register, login, JWT validation, publishes `user.registered` |
| `user-data-management-service` | Java, WebFlux + R2DBC | 8000 | PostgreSQL + PostGIS, Redis | User profiles, addresses, notification settings, geocoding, recipient lookup |
| `template-service` | Kotlin, Spring Boot | 8003 | MongoDB, Redis cache | Notification and email templates |
| `notification-service` | Java, Spring Boot | 8004 | MongoDB, Redis | Consumes confirmations, renders templates, selects recipients, publishes deliveries |
| `message-delivery-service` | Rust, Tokio | 8005 | — | Consumes the delivery queue and sends email/push/SMS |
| `filesystem-service` | Kotlin, Spring Boot | 8002 | PostgreSQL, S3 | Uploads, NSFW moderation, file metadata, presigned URLs, file linking |
| `emergency-situation-request-service` | Rust, Axum + SQLx | 8006 | PostgreSQL | Emergency reports and status workflow, publishes `emergency.confirmed` |
| `test-lab-service` | Rust, Axum + MongoDB | 8010 | MongoDB | Starts k6 load tests, stores results, controls runtime test mode |
| `discovery-server` | Java, Eureka | 8761 | — | Service registry for the Spring services (Rust services do not register) |
| `rescue-panel` | Nuxt 4 / Vue 3 / TypeScript | 3000 internal | — | Administrator and rescue-operator interface |

## Communication styles

### Synchronous HTTP / JSON

Used for user-facing requests and internal request/response calls:

- panel/mobile → Caddy → `api-gateway`;
- gateway → `rate-limiter`, `load-balancer`, then the target service;
- `notification-service` → `template-service` to read a template;
- `notification-service` → `user-data-management-service` for recipients and geographic lookup;
- `user-data-management-service` → Nominatim for geocoding.

### Kafka events

Kafka is used for asynchronous business events:

| Topic | Producer | Consumer | Purpose |
|---|---|---|---|
| `user.registered` | authentication-service | user-data-management-service | Create the profile from registration data |
| `user.updated` | user-data-management-service | — | Profile update notification |
| `user.deleted` | user-data-management-service | — | Profile deletion notification |
| `emergency.confirmed` | emergency-situation-request-service | notification-service | Start an alert after a rescue operator confirms a report |
| `file.moderated` | filesystem-service | — | Moderation result (kept for audit/integration) |

### RabbitMQ queue

`notification.delivery` is the delivery queue. The notification service produces one message per recipient/channel; the Rust delivery worker consumes it and sends email, push or SMS. The exchange is `notification.exchange`.

### Data stores

| Store | Used by | Data |
|---|---|---|
| PostgreSQL | authentication, user-data, emergency, filesystem | Accounts, profiles, addresses, emergencies, file metadata |
| PostGIS | user-data | `GEOGRAPHY(Point,4326)`, spatial index, radius queries |
| MongoDB | template, notification, test-lab | Templates, notification history, operator broadcasts, test runs |
| Redis | rate-limiter, template, notification | Token buckets, template cache, notification cache |
| Amazon S3 | filesystem | Photos/videos and moderation evidence |
| Nominatim | user-data | Address → latitude/longitude |

## Main flows

### 1. Registration and geocoding

```mermaid
sequenceDiagram
    participant App as Mobile app
    participant Auth as authentication-service
    participant Kafka as Kafka
    participant User as user-data-management-service
    participant Geo as Nominatim
    participant DB as PostgreSQL + PostGIS

    App->>Auth: POST /api/v1/auth/register
    Auth->>DB: create account
    Auth->>Kafka: user.registered
    Kafka->>User: user.registered
    User->>User: create profile
    User->>Geo: geocode address
    Geo-->>User: latitude, longitude
    User->>DB: store geography(Point,4326)
    Auth-->>App: JWT + userId
```

If geocoding fails, the user is still created and `geocode_status` is marked as failed; radius targeting will not include them until a backfill succeeds.

### 2. Incident report with files

```mermaid
sequenceDiagram
    participant App as Mobile app
    participant GW as api-gateway
    participant FS as filesystem-service
    participant S3 as Amazon S3
    participant ML as NSFW model
    participant EM as emergency-service

    App->>GW: POST /api/v1/files (multipart)
    GW->>FS: upload batch
    FS->>ML: moderate each image/video frame
    alt approved
        FS->>S3: upload object
        FS-->>App: fileId + presigned/object URL + APPROVED
    else rejected
        FS-->>App: fileId + REJECTED + confidence
    end
    App->>GW: POST /api/v1/emergencies (approved files)
    GW->>EM: create report
    App->>GW: PATCH /api/v1/files/link
    GW->>FS: link file ids to emergency id
```

The operator then reviews the report in the panel and changes `REPORTED → UNDER_REVIEW → CONFIRMED` (or `REJECTED`).

### 3. Confirmed emergency → notification

```mermaid
sequenceDiagram
    participant Panel as Rescue panel
    participant EM as emergency-service
    participant Kafka as Kafka
    participant N as notification-service
    participant T as template-service
    participant U as user-data-service
    participant M as MongoDB
    participant Q as RabbitMQ
    participant D as message-delivery

    Panel->>EM: PATCH /api/v1/emergencies/{id}/status (CONFIRMED)
    EM->>Kafka: emergency.confirmed
    Kafka->>N: emergency.confirmed
    N->>T: GET template
    N->>U: recipients for city/street or radius
    N->>M: save notifications
    N->>Q: notification.delivery
    Q->>D: delivery event
    D->>D: email / push / SMS
```

### 4. Operator manual broadcast

The panel calls `POST /api/v1/notifications/broadcast`. The notification service:

1. resolves recipients by all users, exact city/street or PostGIS radius;
2. renders the message and the type-specific email template;
3. stores a `Notification` per recipient;
4. enqueues one delivery per enabled channel;
5. stores an `OperatorBroadcast` history record with counts and timeline.

### 5. File access

The bucket is private. `GET /api/v1/files/{id}/url` returns a short-lived presigned S3 URL (15 minutes). Clients use it for inline image/video preview instead of exposing the bucket.

## Deployment topology

```mermaid
flowchart TB
    Internet[Internet] --> Caddy[Caddy :80/:443]
    Caddy --> Panel[rescue-panel :3000]
    Caddy --> Gateway[api-gateway :8007]
    Caddy --> Jenkins[jenkins :8080]
    Caddy --> Grafana[grafana :3000]

    subgraph Compose[Docker Compose network: sensa-network]
        Gateway
        Panel
        Services[12 application services]
        PG[(PostgreSQL/PostGIS)]
        Mongo[(MongoDB)]
        Redis[(Redis)]
        Kafka[(Kafka + Zookeeper)]
        Rabbit[(RabbitMQ)]
        Prom[Prometheus]
        Loki[Loki + Alloy]
        Exporters[node-exporter / cAdvisor / DB exporters]
    end

    Jenkins -->|SSH rollout| Compose
    Prom --> Grafana
    Loki --> Grafana
```

- Compose project: `sensa`; network: `sensa-network`.
- Jenkins is a separate compose project on the same host (`sensa-jenkins`, agents `gradle`/`rust`).
- Kubernetes is optional: the `k8s/` chart deploys a stateless slice (panel, gateway, load balancer, rate limiter, authentication, emergency, template) while data services remain in Compose.

## Architectural notes

- Rust services are deliberately outside Eureka. The load-balancer uses a static YAML registry so Java, Kotlin and Rust services can coexist behind one gateway.
- The API gateway does not validate JWTs itself; it forwards the `Authorization` header. Each business service validates the token and derives `userId`.
- In test mode, the gateway adds `X-Sensa-Test-Mode` and `X-Sensa-Test-Run`; notification persistence/delivery and S3 uploads are suppressed while the rest of the flow still executes.
- The current production deployment (at the time of writing) runs the `radius-geo` branch code; the branch is not merged into `master` yet.
