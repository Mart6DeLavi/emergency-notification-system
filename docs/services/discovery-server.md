# discovery-server

## Role

Netflix Eureka service registry used by the Spring Boot services. It lets Java/Kotlin services find each other by application name.

## Technology

| Item | Value |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot + Eureka Server |
| Port | `8761` |
| Database | none |
| Dashboard | `http://<host>:8761` |

## Registration

Spring services register themselves with:

```yaml
eureka:
  client:
    serviceUrl:
      defaultZone: http://discovery-server:8761/eureka/
```

The server runs with `register-with-eureka: false` and `fetch-registry: false`.

## Which services use it

- authentication-service;
- user-data-management-service;
- template-service;
- notification-service;
- filesystem-service;
- discovery-server itself (server mode).

Rust services (`api-gateway`, load-balancer, rate-limiter, emergency, filesystem? no — filesystem is Kotlin, message-delivery, test-lab) do not register with Eureka. The gateway reaches all services through the static `load-balancer-service` registry, which keeps the topology uniform across languages.

## Interactions

- ← Spring services: registration and registry fetch.
- No database, Kafka, RabbitMQ or direct business calls.
