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

Qeue covers:

- Accounts: sign-up with email confirmation, login with a temporary lockout after repeated failures, password reset and password change.
- Event builder fields: format, category, banner image, venue, timezone, start and end time, capacity, and a draft, publish, and cancel lifecycle. Cancelling an event cancels its registrations and emails attendees.
- Registration questions and stored attendee answers.
- Registration types with per-type capacity enforcement.
- Agenda, sessions, and speakers.
- Organizer attendee list with status, type, and search filters, registration details, and CSV export.
- Ticket-code check-in; the database holds only a hash of each code.
- Emails for registration, cancellation, check-in, email confirmation and password reset, with a log of each send.
- Event analytics: capacity, confirmed and cancelled registrations, available seats, check-ins, no-shows, and a per-type breakdown.
- Post-event survey definitions and attendee survey submissions.
- OpenAPI and AsyncAPI contracts for the HTTP APIs and RabbitMQ messages.

Public event pages show each event's capacity and when the event or a registration type is sold out. The seats left come from `registration-service`, which owns the registration counts; organizers see them in analytics too.

## Architecture

Qeue is a set of small Spring Boot services behind a single API gateway, plus a React browser client. Services own their own PostgreSQL databases and never read each other's tables. They share state through RabbitMQ messages backed by transactional outbox tables.

All active runtime code lives under `services/` and `web-client/`.

| Component | Port | Responsibility |
| --- | ---: | --- |
| `services/identity-service` | `4001` | Sign-up, email verification, login and lockout, password reset and change, BCrypt password hashing, JWT issuing, and the account outbox. |
| `services/gateway-service` | `8080` | Browser-facing API gateway, JWT validation, role checks, and downstream proxy routing. |
| `services/event-service` | `4000` | Event lifecycle, event setup, registration-question definitions, registration-type definitions, speakers, sessions, surveys, and the event outbox. |
| `services/registration-service` | `4002` | Registration correctness, event inventory projection, seat availability, registration answers, tickets, check-in, attendee lists, CSV export, analytics, survey submissions, and the registration outbox. |
| `services/notification-worker` | `4003` | RabbitMQ notification consumer, email rendering, notification logs, and SMTP delivery (Mailpit locally). |
| `web-client` | Compose `3000`, Vite `5173` | React and Vite browser UI for public browsing, auth, organizer workflows, attendee registration, tickets, check-in, analytics, and surveys. |

Backend services publish no ports; the web client, gateway, Postgres, RabbitMQ and Mailpit bind to `127.0.0.1` ([compose.yaml](compose.yaml)).

## How It Works

Two flows are worth understanding before reading the code.

### Request flow

1. The browser sends API calls to `/api` on its own origin; nginx (or Vite in dev mode) forwards them to the gateway. It never calls the backend services directly.
2. The gateway validates the JWT, checks the caller's role, and routes the request to the correct downstream service with the caller's identity in `X-User-*` headers.
3. Services trust those headers only because nothing but the gateway can reach them: Compose publishes no service ports ([compose.yaml](compose.yaml)), and in Kubernetes they are `ClusterIP` only, behind network policies that admit only the gateway to their API ports ([deploy/k8s/README.md](deploy/k8s/README.md)).

This keeps the browser pointed at one API origin and keeps authentication logic in one place.

### Message flow

Services do not read each other's databases. When something happens in one service that another service needs to know about, the producing service writes the change and a message row to its own outbox table in the same database transaction. A publisher then forwards outbox rows to a RabbitMQ topic exchange: `qeue.accounts` for account messages, `qeue.events` for the rest.

- `identity-service` publishes a message for each email confirmation or password reset link.
- `event-service` publishes `EventPublished`, `EventCancelled` and `SurveyPublished`. Registration types and questions are frozen after publish, so `EventPublished` carries every active one. A survey can be added later, so each new survey is its own message, carrying its questions.
- `registration-service` keeps a local projection of those messages, enforces capacity and validates answers and survey ids locally, and publishes registration and check-in messages through its own outbox. When an event is cancelled it cancels the event's registrations.
- `notification-worker` consumes the account, registration and check-in messages, sends each email, and logs the result.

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
  compose.yaml           Local Docker Compose stack
  Dockerfile             One image build for every service
  deploy/k8s/            Kubernetes manifests with Kustomize overlays
  deploy/prometheus/     Prometheus alert rules
  .env.example           Local-only secrets template for Compose
```

## Tech Stack

- Java 25 and Spring Boot 4.2 for the backend services.
- Spring MVC for the HTTP APIs.
- Spring Security with the OAuth2 resource server (Nimbus JWT) at the gateway, and Spring Cloud Gateway (Spring Cloud 2026.0) for routing.
- Spring Data JPA and Flyway for relational persistence and migrations.
- PostgreSQL 18 for the local service databases.
- Testcontainers PostgreSQL for every database test; there is no H2.
- RabbitMQ topic exchange plus transactional outbox tables for cross-service messages.
- React 19, TypeScript, Vite, Tailwind CSS v4, shadcn/ui, React Router 8 (data mode), TanStack Query and openapi-fetch for the UI.
- Docker Compose for the full local developer stack.
- Kubernetes manifests with Kustomize: a base, a local overlay for kind and a prod overlay.
- Mailpit for local email inspection.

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
docker compose up --build -d
```

Compose reads the root `.env` and will not start until every key in `.env.example` has a value ([Configuration Notes](#configuration-notes)).

A stack started before Compose moved to the root runs under the project name `infra`. Remove it once with `docker compose -p infra down -v`, which wipes its local data. The seed data returns on the next `up`.

Volumes created before 22 December 2026 no longer work: Flyway rejects the old database schema and the broker lacks the `qeue.accounts` permissions. Run `docker compose down -v` once, and the seed data returns on the next `up`.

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

A new sign-up signs in only after its email is confirmed: open the link from Mailpit (`http://localhost:8025`) and type the password. A forgotten password is reset from a Mailpit link too ("Forgot password?" on the sign-in page).

Everyday commands, from the repository root:

```sh
docker compose ps                 # status
docker compose logs -f <service>  # follow one service
docker compose down               # stop
docker compose down -v            # stop and wipe the database and broker volumes
```

`deploy/k8s/overlays/local/01-create-databases.sh` creates the four service databases and users, and `deploy/k8s/overlays/local/rabbitmq.conf` creates one broker user per service plus the `qeue_admin` login. Both run only on an empty volume, so changing a password in `.env` needs `down -v`.

A second checkout can run beside the first: set `COMPOSE_PROJECT_NAME` and its own host ports in that checkout's `.env`.

## Run The UI In Vite Dev Mode

Use this when you want hot reload while the backend services run in Compose:

```sh
docker compose up --build -d postgres rabbitmq mailpit identity-service event-service registration-service notification-worker gateway-service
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
docker compose up -d postgres rabbitmq mailpit
```

Then run a service from the repository root, with values from your `.env`. Example:

```sh
EVENT_DB_USERNAME=qeue_event_user \
EVENT_DB_PASSWORD=<from .env> \
RABBITMQ_USERNAME=qeue_event \
RABBITMQ_PASSWORD=<RABBITMQ_EVENT_PASSWORD from .env> \
./mvnw -pl services/event-service spring-boot:run
```

The other services follow the same pattern: their database user is `qeue_<service>_user`, and each property and its default, if it has one, are in its `application.properties`. Identity, registration and the gateway also need their secrets, and the notification worker needs `SMTP_FROM` and `WEB_URL` ([Configuration Notes](#configuration-notes)).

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

The Playwright smoke signs up, confirms the email through Mailpit, registers for the seed event and checks in. It needs the Compose stack up on the default ports. Sign-in is rate limited, so leave about a minute between runs:

```sh
cd web-client
npx playwright install chromium
npm run e2e
```

Kubernetes manifest validation renders base, the local overlay and the prod overlay and checks their shape (needs `kubectl`, `yq` and `jq`). The local overlay needs its secret file first (see [deploy/k8s/README.md](deploy/k8s/README.md)):

```sh
cp -n deploy/k8s/overlays/local/local.env.example deploy/k8s/overlays/local/local.env
bash .github/scripts/check-manifests.sh
```

## API Contracts

- Identity API: `contracts/openapi/identity-api.yaml`
- Event API: `contracts/openapi/event-api.yaml`
- Registration API: `contracts/openapi/registration-api.yaml`
- Platform messages: `contracts/asyncapi/event-platform-events.yaml`

After editing an OpenAPI file, run `npm run gen:api` in `web-client/` to regenerate `src/lib/api-types.ts`; CI fails if it is stale (see [CI](#ci)).

Manual request examples live in `api-requests/`, in the JetBrains HTTP Client format. Run `identity-service/login.http` first: it stores the tokens the other files use.

## Local Kubernetes

To run the stack on kind, follow [deploy/k8s/README.md](deploy/k8s/README.md).

## Configuration Notes

- `.env.example` lists every key Compose needs, with local-only dummy passwords. The optional keys are named in its last line.
- Keep real secrets out of Git.
- `IDENTITY_JWT_PRIVATE_KEY` and `IDENTITY_JWT_PUBLIC_KEY` are required: the base64 of a PEM RSA key pair of at least 2048 bits. Identity signs with the private key; the gateway verifies with the public key. Generate them into the gitignored `secrets/` folder and `.env`:

  ```sh
  mkdir -p secrets
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out secrets/jwt-private.pem
  openssl pkey -in secrets/jwt-private.pem -pubout -out secrets/jwt-public.pem
  echo "IDENTITY_JWT_PRIVATE_KEY=$(openssl base64 -A -in secrets/jwt-private.pem)" >> .env
  echo "IDENTITY_JWT_PUBLIC_KEY=$(openssl base64 -A -in secrets/jwt-public.pem)" >> .env
  ```

- `REGISTRATION_TICKET_SECRET` is required and must be at least 32 bytes (`openssl rand -base64 48`). Registration derives ticket codes from it, so changing it changes every ticket code.
- Listeners and outbox publishers always run; tests turn them off. `RABBITMQ_USERNAME` and `RABBITMQ_PASSWORD` are required, with no default. Each broker service has its own user (`qeue_identity`, `qeue_event`, `qeue_registration`, `qeue_notification`), with its password in `RABBITMQ_IDENTITY_PASSWORD`, `RABBITMQ_EVENT_PASSWORD`, `RABBITMQ_REGISTRATION_PASSWORD` or `RABBITMQ_NOTIFICATION_PASSWORD`.
- The notification worker always sends email, from the required `SMTP_FROM`. Compose sends it to Mailpit from `noreply@qeue.local`. Verification and reset links open the required `WEB_URL`, which Compose sets to the local web client.

## CI

Two GitHub Actions workflows run on each pull request and each push to `main`; any failure fails the run.

- `.github/workflows/ci.yml` has one job per area:
  - `backend`: `./mvnw verify`.
  - `house-rules`: files copied across services match, code and config cite no internal rule ids, and Compose accepts `.env.example` with the secrets added but refuses to start without them. Dependabot waits 7 days before each update, and the managed Tomcat has a known security fix.
  - `web`: the `npm run gen:api` drift check, lint, tests, build and `npm audit`.
  - `e2e`: starts Compose with a `.env` generated per run, runs the Playwright smoke, and checks that nginx logs no query or referrer.
  - `images-and-manifests`: the Docker image builds, the Kubernetes manifest checks and the Prometheus alert rule check.
  - `workflow-lint`: actionlint.
- `.github/workflows/gitleaks.yml`: a gitleaks scan of the full history. `.gitleaksignore` lists the reviewed false positives.

Dependabot (`.github/dependabot.yml`) opens monthly updates for Maven, npm, Docker base images and the actions, each at least 7 days after its release.

Run the two scanners locally with Docker:

```sh
docker run --rm -v "$PWD":/repo -w /repo rhysd/actionlint:1.7.12 -color
docker run --rm -v "$PWD":/repo -w /repo ghcr.io/gitleaks/gitleaks:v8.30.1 git --redact --verbose .
```
