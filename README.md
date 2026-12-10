<div align="center">

<img src=".github/assets/logo.png" alt="Qeue logo" width="320" />

**Event management, built as small microservices.**

Organizers publish events. Attendees register. Capacity never oversells.

![Java](https://img.shields.io/badge/Java-25-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-6DB33F)
![React](https://img.shields.io/badge/React-19-61DAFB)
![TypeScript](https://img.shields.io/badge/TypeScript-5-3178C6)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18-4169E1)
![RabbitMQ](https://img.shields.io/badge/RabbitMQ-topic%20exchange-FF6600)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED)

</div>

# Qeue

Qeue is a Java and Spring event-management platform for organizers and attendees. It is a learning portfolio project built as a small microservice system.

The product goal is simple: organizers can build and publish events, attendees can register without overselling capacity, and organizers can run basic event operations such as attendee management, check-in, analytics, notifications, and surveys.

## Table of Contents

- [Current Feature Scope](#current-feature-scope)
- [Architecture](#architecture)
- [How It Works](#how-it-works)
- [Repository Layout](#repository-layout)
- [Tech Stack](#tech-stack)
- [Prerequisites](#prerequisites)
- [Run The Full Local App](#run-the-full-local-app)
- [Run The UI In Vite Dev Mode](#run-the-ui-in-vite-dev-mode)
- [Run Services Individually](#run-services-individually)
- [Verification](#verification)
- [API Contracts](#api-contracts)
- [Local Kubernetes](#local-kubernetes)
- [Configuration Notes](#configuration-notes)
- [CI](#ci)

## Current Feature Scope

The active implementation covers the full event-platform scope:

- Event builder fields: format, category, banner image, venue, timezone, start and end time, capacity, and a draft, publish, and cancel lifecycle. Cancelling an event cancels its registrations and emails attendees.
- Registration questions and stored attendee answers.
- Registration types with per-type capacity enforcement.
- Agenda, sessions, and speakers.
- Organizer attendee list with status, type, and search filters, sorting, registration detail data, and CSV export.
- Ticket-code check-in; the database holds only a hash of each code.
- Email notifications and notification logs for registration, cancellation, and check-in.
- Event analytics: capacity, confirmed and cancelled registrations, available seats, check-ins, no-shows, and a per-type breakdown.
- Post-event survey definitions and attendee survey submissions.
- OpenAPI and AsyncAPI contracts for the HTTP APIs and RabbitMQ messages.

Public event pages show total capacity. Remaining capacity is available to organizers through analytics. It is not exposed on public event detail because registration capacity is owned by `registration-service`, and the project avoids cross-service database reads.

## Architecture

Qeue is a set of small Spring Boot services behind a single API gateway, plus a React browser client. Services own their own PostgreSQL databases and never read each other's tables. They share state through RabbitMQ messages backed by transactional outbox tables.

All active runtime code lives under `services/` and `web-client/`.

| Component | Port | Responsibility |
| --- | ---: | --- |
| `services/identity-service` | `4001` | Sign-up, login, BCrypt password hashing, JWT issuing, and `/api/auth/me`. |
| `services/gateway-service` | `8080` | Browser-facing API gateway, JWT validation, role checks, and downstream proxy routing. |
| `services/event-service` | `4000` | Event lifecycle, event setup, registration-question definitions, registration-type definitions, speakers, sessions, surveys, and the event outbox. |
| `services/registration-service` | `4002` | Registration correctness, event inventory projection, registration answers, tickets, check-in, attendee lists, CSV export, analytics, survey submissions, and the registration outbox. |
| `services/notification-worker` | `4003` | RabbitMQ notification consumer, email rendering, notification logs, and optional SMTP delivery (Mailpit locally). |
| `web-client` | Compose `3000`, Vite `5173` | React and Vite browser UI for public browsing, auth, organizer workflows, attendee registration, tickets, check-in, analytics, and surveys. |

Backend services publish no ports; the web client, gateway, Postgres, RabbitMQ and Mailpit bind to `127.0.0.1` ([infra/README.md](infra/README.md)).

## How It Works

Two flows are worth understanding before reading the code.

### Request flow

1. The browser sends API calls to `/api` on its own origin; nginx (or Vite in dev mode) forwards them to the gateway. It never calls the backend services directly.
2. The gateway validates the JWT, checks the caller's role, and routes the request to the correct downstream service with the caller's identity in `X-User-*` headers.
3. Services trust those headers only because nothing but the gateway can reach them: Compose publishes no service ports ([infra/README.md](infra/README.md)), and Kubernetes keeps them cluster-internal, with one known gap ([deploy/k8s/README.md](deploy/k8s/README.md)).

This keeps the browser pointed at one API origin and keeps authentication logic in one place.

### Message flow

Services do not read each other's databases. When something happens in one service that another service needs to know about, the producing service writes the change and a message row to its own outbox table in the same database transaction. A publisher then forwards outbox rows to a RabbitMQ topic exchange.

- `event-service` publishes `EventPublished`, `EventCancelled` and `SurveyPublished`. Registration types and questions are frozen after publish, so `EventPublished` carries them all. A survey can be added later, so each new survey is its own message, carrying its questions.
- `registration-service` keeps a local projection of those messages, enforces capacity and validates answers and survey ids locally, and publishes registration and check-in messages through its own outbox. When an event is cancelled it cancels the event's registrations.
- `notification-worker` consumes registration and check-in messages, writes a notification log, and sends the email.

A row is marked published only after RabbitMQ confirms it, so a crash or broker outage delays a message instead of dropping it. Delivery is at least once, so every consumer ignores duplicates.

## Repository Layout

```text
qeue/
  services/              Spring Boot services
    identity-service/
    gateway-service/
    event-service/
    registration-service/
    notification-worker/
  web-client/            React and Vite browser UI
  pom.xml, mvnw          Maven parent of every service, and the one wrapper
  contracts/             API and event contracts
    openapi/             HTTP API specs (identity, event, registration)
    asyncapi/            RabbitMQ message specs
  api-requests/          Manual HTTP request examples per service
  infra/                 Local Docker Compose stack
  deploy/k8s/            Kubernetes manifests with Kustomize overlays
  .env.example           Local-only credentials and ports template
```

## Tech Stack

- Java 25 and Spring Boot 4.2 for the backend services.
- Spring MVC for the HTTP APIs.
- Spring Security with the OAuth2 resource server (Nimbus JWT) at the gateway, and Spring Cloud Gateway (Spring Cloud 2026.0) for routing.
- Spring Data JPA and Flyway for relational persistence and migrations.
- PostgreSQL 18 for the local service databases.
- Testcontainers PostgreSQL for every database test; there is no H2.
- RabbitMQ topic exchange plus transactional outbox tables for cross-service messages.
- React 19, TypeScript, Vite, Tailwind CSS v4, shadcn/ui, and React Router 8 for the UI.
- Docker Compose for the full local developer stack.
- Kubernetes manifests with Kustomize for local deployment shape validation.
- Mailpit for local email inspection when notification delivery is enabled.

Why these tools:

- Docker Compose gives one command to run the complete local platform.
- Kubernetes manifests document the deployable service shape without requiring Kubernetes for daily development.
- RabbitMQ plus the outbox keeps event publication durable enough for a microservice learning project.
- Flyway keeps schema changes explicit and repeatable across local, test, and container runs.
- Gateway-owned JWT validation keeps browser clients pointed at one API origin and checks tokens in one place.

## Prerequisites

- Java 25.
- Docker with Docker Compose.
- Node 26 LTS or newer, and npm.
- `kubectl`, only if validating or applying Kubernetes manifests.
- `kind`, only if running the Kubernetes walkthrough.

## Run The Full Local App

From the repository root:

```sh
cp .env.example .env
# Generate the JWT key pair into .env and set REGISTRATION_TICKET_SECRET first (see Configuration Notes below).
docker compose --env-file .env -f infra/docker-compose.yml up --build
```

Compose reads the root `.env` only through `--env-file`, and will not start until the key pair and the ticket secret are set ([Configuration Notes](#configuration-notes)).

A stack first started on PostgreSQL 16 needs `docker compose -f infra/docker-compose.yml down -v` once, because PostgreSQL 18 cannot open a 16 data folder. This wipes the local data. The seed data returns on the next `up`.

Local URLs:

- Web UI: `http://localhost:3000`
- Gateway API: `http://localhost:8080`
- RabbitMQ management: `http://localhost:15672`, login `qeue_admin` with `RABBITMQ_ADMIN_PASSWORD`
- Mailpit: `http://localhost:8025`

Seed accounts (loaded only under the `local` Spring profile, never in production):

| Role | Email | Password |
| --- | --- | --- |
| Organizer | `organizer@qeue.local` | `LocalDevPassword1!` |
| Attendee | `attendee@qeue.local` | `LocalDevPassword1!` |

Status, stop, and reset commands are in [infra/README.md](infra/README.md).

## Run The UI In Vite Dev Mode

Use this when you want hot reload while the backend services run in Compose:

```sh
docker compose --env-file .env -f infra/docker-compose.yml up --build postgres rabbitmq mailpit identity-service event-service registration-service notification-worker gateway-service
cd web-client
npm install
npm run dev
```

Vite proxies `/api` to the gateway on `localhost:8080`, so the browser stays same-origin.

Open:

```text
http://localhost:5173
```

## Run Services Individually

Start shared infrastructure first:

```sh
docker compose --env-file .env -f infra/docker-compose.yml up postgres rabbitmq mailpit
```

Then run a service from the repository root, with values from your `.env`. Example:

```sh
EVENT_DB_URL=jdbc:postgresql://localhost:5432/qeue_event \
EVENT_DB_USERNAME=qeue_event_user \
EVENT_DB_PASSWORD=<from .env> \
RABBITMQ_USERNAME=qeue_event \
RABBITMQ_PASSWORD=<RABBITMQ_EVENT_PASSWORD from .env> \
./mvnw -pl services/event-service spring-boot:run
```

The other services follow the same pattern. Every variable they need is in `.env.example`.

## Verification

[CI](#ci) runs every check below on each pull request and each push to `main`.

Backend tests for all five services, from the repository root (Docker must be running for Testcontainers):

```sh
./mvnw test
```

Frontend checks (tests, build, then ESLint and dead-code lint):

```sh
cd web-client
npm test
npm run build
npm run lint
```

Kubernetes manifest validation. The overlay needs its secret file first (see [deploy/k8s/README.md](deploy/k8s/README.md)):

```sh
cp -n deploy/k8s/overlays/local/local.env.example deploy/k8s/overlays/local/local.env
kubectl kustomize deploy/k8s/overlays/local
```

## API Contracts

- Identity API: `contracts/openapi/identity-api.yaml`
- Event API: `contracts/openapi/event-api.yaml`
- Registration API: `contracts/openapi/registration-api.yaml`
- Platform messages: `contracts/asyncapi/event-platform-events.yaml`

After editing an OpenAPI file, run `npm run gen:api` in `web-client/` to regenerate `src/lib/api-types.ts`; CI fails if it is stale (see [CI](#ci)).

Manual request examples live in `api-requests/`.

## Local Kubernetes

To run the stack on kind, follow [deploy/k8s/README.md](deploy/k8s/README.md).

## Configuration Notes

- `.env.example` contains local-only dummy credentials and ports.
- Keep real secrets out of Git.
- `IDENTITY_JWT_PRIVATE_KEY` and `IDENTITY_JWT_PUBLIC_KEY` are required: the base64 of a PEM RSA key pair of at least 2048 bits. Identity signs with the private key; the gateway verifies with the public key. Generate them into the gitignored `secrets/` folder and `.env`:

  ```sh
  mkdir -p secrets
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out secrets/jwt-private.pem
  openssl pkey -in secrets/jwt-private.pem -pubout -out secrets/jwt-public.pem
  echo "IDENTITY_JWT_PRIVATE_KEY=$(openssl base64 -A -in secrets/jwt-private.pem)" >> .env
  echo "IDENTITY_JWT_PUBLIC_KEY=$(openssl base64 -A -in secrets/jwt-public.pem)" >> .env
  ```

- `REGISTRATION_TICKET_SECRET` is required and must be at least 32 bytes. Registration derives ticket codes from it, so changing it changes every ticket code.
- Listeners and outbox publishers always run; tests turn them off. `RABBITMQ_USERNAME` and `RABBITMQ_PASSWORD` are required, with no default. Each broker service has its own user (`qeue_event`, `qeue_registration`, `qeue_notification`), with its password in `RABBITMQ_EVENT_PASSWORD`, `RABBITMQ_REGISTRATION_PASSWORD` or `RABBITMQ_NOTIFICATION_PASSWORD`.
- `SMTP_ENABLED=true` sends rendered notification emails to Mailpit. Otherwise notification logs are still recorded with status `SKIPPED`.

## CI

Two GitHub Actions workflows run on each pull request and each push to `main`; any failure fails the run.

- `.github/workflows/ci.yml`: `./mvnw verify`, the web client's `npm run gen:api` drift check, lint, tests, build and `npm audit`, the Docker image builds, the Kubernetes render, and actionlint.
- `.github/workflows/gitleaks.yml`: a gitleaks scan of the full history. `.gitleaksignore` lists the reviewed false positives.

Dependabot (`.github/dependabot.yml`) opens weekly updates for Maven, npm, Docker base images and the actions.

Run the two scanners locally with Docker:

```sh
docker run --rm -v "$PWD":/repo -w /repo rhysd/actionlint:1.7.12 -color
docker run --rm -v "$PWD":/repo -w /repo ghcr.io/gitleaks/gitleaks:v8.30.1 git --redact --verbose .
```
