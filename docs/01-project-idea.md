# 1. Project idea and goal

## Problem

During a fire, accident, evacuation or severe-weather event, people need a fast and trustworthy warning. A generic message sent to an entire city creates noise, while a message sent only to one exact street misses people nearby who are also in danger.

The second problem is verification. A user report may be real, mistaken or contain inappropriate content. Other users should not receive an alert until a rescue operator has reviewed the report and confirmed that it describes a real emergency.

## Idea

SENSA is a two-direction emergency-notification system.

1. **Bottom-up reporting.** A user opens the mobile app, describes an incident, attaches photos or videos and enters the location. Files are uploaded to object storage, automatically checked by an ML moderation model, and linked to an emergency report. Rescue operators see the report in the web panel and change its status.
2. **Top-down alerting.** After verification, the operator confirms the emergency. The backend renders an alert from a template and selects users in the affected area. Notifications are stored in-app and delivered through the channels the user enabled: push, email or SMS. Operators can also send a manual alert to all users or to a geographic area.

The area can be defined by city and street, or by a map centre and radius. The radius path uses geocoded coordinates and PostGIS; if coordinates are unavailable it falls back to exact city/street matching.

## Goal

Build a working prototype that demonstrates:

- Java/Kotlin/Spring Boot microservices for business logic;
- Rust services for the API gateway, load balancing, rate limiting, emergency requests, delivery worker and test lab;
- Kafka for inter-service events;
- RabbitMQ for the notification delivery queue;
- PostgreSQL with PostGIS for transactional and geospatial data;
- MongoDB for templates, notifications and test-run history;
- Redis for rate limiting and caching;
- Amazon S3 for user attachments with presigned access;
- an ONNX/DJL NSFW moderation model;
- a Nuxt/Vue/TypeScript operator panel;
- native iOS (SwiftUI) and Android (Kotlin/Compose) clients;
- Jenkins CI/CD, Docker Compose, Caddy TLS and Grafana/Prometheus/Loki monitoring.

## Primary users

| Actor | What they do |
|---|---|
| Citizen / mobile user | Registers with an address, reports incidents, uploads evidence, receives alerts, views report history and profile settings |
| Rescue operator | Reviews reports, opens attachments, confirms/rejects reports, sends alerts and monitors delivery results |
| Administrator / tester | Manages templates, runs load tests and inspects the Test Lab history |

## Scope of the prototype

Implemented:

- registration, login and JWT authentication;
- user profile, address and notification preferences;
- incident reporting with batch file upload, per-file moderation and file-to-report linking;
- operator report review and status workflow;
- template-based and operator-authored broadcasts;
- city/street and PostGIS radius targeting;
- in-app notifications, Brevo SMTP email, FCM/SNS integration points;
- emergency history, broadcast history and delivery statistics;
- load testing with k6 through Test Lab;
- CI/CD and production-style deployment with TLS and monitoring.

Not part of the current prototype:

- real App Store/TestFlight or Google Play distribution;
- production push credentials and production SMS provider;
- real rescue-service identity and role management;
- a full Tailwind rewrite of every panel page (the Tailwind module is installed, but the existing custom CSS is still used extensively).
