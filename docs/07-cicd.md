# 7. CI/CD and GitHub integration

## Overview

```mermaid
flowchart LR
    Dev[Developer] -->|git push master| GH[GitHub repository]
    GH -->|webhook| J[Jenkins controller<br/>sensa-jenkins]
    J --> G[gradle agent]
    J --> R[rust agent]
    G -->|Quality / Build / Security / Deploy| DI[Docker images]
    R -->|Quality / Build / Security / Deploy| DI
    DI -->|single Rollout stage| H[Deployment host<br/>/opt/sensa]
    H -->|docker compose up| S[SENSA stack]
    S --> C[Caddy + domains]
```

## Jenkins topology

| Component | Purpose |
|---|---|
| Jenkins controller `sensa-jenkins` | UI, job scheduling, credentials, build history |
| `gradle` agent | Java/Kotlin quality, build, Docker build, Trivy |
| `rust` agent | Rust quality, build, Docker build, Trivy |
| Docker socket | Agents build images on the host Docker daemon |
| Gradle/Cargo cache volumes | Speed up repeated builds |
| `sensa-deploy-ssh` | SSH key used by Rollout to reach the deployment host |

Public Jenkins: `https://jenkins.sensanotify.com`.

## Pipeline

The root `Jenkinsfile` is scripted. The service list lives in `jenkins/services.groovy`; stage implementations live in `jenkins/vars/*.groovy` and are aggregated by `jenkins/ci.groovy`.

For every service, four stages run in parallel:

1. **Quality**
   - Gradle: `./gradlew --no-daemon test`
   - Rust: `cargo test`
2. **Build**
   - Gradle: `./gradlew --no-daemon assemble`
   - Rust: `cargo build --release`
   - Docker: `sensa/<service>:<BUILD_NUMBER>` and `:latest`
3. **Security**
   - Trivy image scan.
   - OS/base-image HIGH/CRITICAL findings are blocking (`--exit-code 1`, `--ignore-unfixed`).
   - Application library findings are report-only (`--exit-code 0`) because some upstream fixes require a major Spring upgrade.
4. **Deploy**
   - Optional `docker login` with `docker-registry-credentials`.
   - Push `:<BUILD_NUMBER>` and `:latest` if the credential exists; otherwise skip push.

After all services, a single **Rollout** stage:

```text
ssh deploy@host.docker.internal
cd /opt/sensa
git fetch origin master
git reset --hard origin/master
IMAGE_TAG=<BUILD_NUMBER> docker compose up -d
IMAGE_TAG=<BUILD_NUMBER> docker compose up -d --no-deps --build rescue-panel
```

Then it:

- waits 20 seconds;
- fails if any container is `Restarting`;
- checks `http://127.0.0.1:8080/actuator/health`;
- checks `https://panel.sensanotify.com`;
- prunes images older than 7 days.

A final **Post Actions** stage runs notification hooks (email prepared but disabled) and interrupts stale Jenkins placeholder tasks.

## GitHub integration

- Jenkins job: `sensa`.
- Branch: `master`.
- Script path: `Jenkinsfile`.
- Webhook: `https://jenkins.sensanotify.com/github-webhook/`.
- Event: push.
- Content type: `application/json`.
- The webhook triggers one pipeline per push; concurrent builds are disabled to protect the 8-vCPU host.

A push to `master` therefore performs test → image build → security scan → optional registry push → one coordinated Compose rollout.

## Deployment model

- Images are built on the host Docker daemon shared by the agents.
- Rollout does not require a registry because the host already has the images; the optional registry push is for portability.
- Compose uses `IMAGE_TAG` to select the build tag for all services.
- Caddy obtains/renews TLS certificates and is the only public HTTP entry point.
- Data services (PostgreSQL/PostGIS, MongoDB, Redis, Kafka, RabbitMQ) remain in Compose.

## Security and operations

- Secrets are stored in `/opt/sensa/.env` and Jenkins credentials, never in Git.
- Trivy gates OS vulnerabilities; application CVEs are visible in the report.
- Jenkins agents mount the Docker socket; access to Jenkins is therefore privileged.
- Caches (`jenkins_gradle_cache`, `jenkins_cargo_cache`) speed up builds but are not part of the deployment.
- The optional `k8s/` Helm chart deploys a stateless slice to k3s; Compose remains the primary deployment.

## Current state

At the time of writing, the server runs the `radius-geo` branch manually (PostGIS radius work, commit `a4a4934`). That branch is not merged into `master`; Jenkins builds and deploys `master`. Merge the branch before relying on Jenkins for the radius version.
