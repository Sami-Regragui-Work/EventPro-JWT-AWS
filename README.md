# 🎟️ EventPro API — JWT Security

A Spring Boot REST API for event ticketing — organizers publish events, clients reserve and pay for tickets, control agents scan tickets at the door, and administrators get an overview — secured end to end with stateless JWT Bearer authentication, role-based authorization, and ownership (anti-BOLA) checks on every owner-scoped resource, with rotating refresh tokens, login rate limiting, and a full security test matrix.

---

## 📋 Table of Contents

- [Overview](#overview)
- [Key Features](#key-features)
- [Technologies Used](#technologies-used)
- [Project Structure](#project-structure)
- [Architecture & Domain Model](#architecture)
- [Getting Started (from a clean machine)](#installation)
- [API Endpoints](#api-endpoints)
- [Security](#security)
- [AWS Deployment](#aws-deployment)
- [CI/CD Pipeline](#cicd-pipeline)
- [Testing](#testing)
- [Troubleshooting & Pitfalls](#troubleshooting)
- [Performance Criteria](#performance-criteria)
- [Author](#author)
- [License](#license)

---

## <div id="overview">🎯 Overview</div>

EventPro models the full life of a paid event: an organizer creates a draft event, attaches priced ticket categories (with stock/quota), adds promotions, and publishes it; a client reserves seats (optionally with a promotion code), pays, receives tickets, and can cancel under the refund rules; a control agent scans a ticket code to check the holder in; administrators follow users, reservations, and an overview dashboard. Two scheduled jobs keep state honest in the background: unpaid reservations expire, and events that are over are completed.

This iteration is the **security one**: compared with the plain API, every route is versioned under `/api/v1`, owner ids disappear from URLs (the caller is identified by the JWT), and access is governed by four roles — `ADMIN`, `ORGANIZER`, `AGENT_CONTROLE`, `CLIENT` — plus per-resource ownership checks in the service layer.

**Main objectives:**

- Authenticate with short-lived JWT access tokens and rotating, revocable refresh tokens — no server-side session.
- Authorize by role at the route level and by ownership at the resource level, hiding foreign resources behind `404`.
- Harden the public surface: BCrypt passwords, rate-limited auth endpoints, uniform `401`/`403` JSON errors, no user enumeration.
- Prove it with tests: an authorization matrix, ownership/BOLA tests, and the error contract are all covered by integration tests.

> ☁️ **AWS deployment:** the API is deployed on AWS (eu-north-1) — EC2
> (Amazon Linux 2023, t3.micro, Amazon Corretto 25) running the JAR as a
> systemd service on port 8082, backed by a private RDS PostgreSQL instance.
> See [AWS Deployment](#aws-deployment) for the architecture and redeploy steps.

---

## <div id="key-features">🛠 Key Features</div>

**1. Authentication & Accounts**

- Public registration (`POST /api/v1/auth/register`) for `CLIENT` and `ORGANIZER` only — `ADMIN` and `AGENT_CONTROLE` cannot self-register (rejected at deserialization).
- Login issues a JWT access token (15 min by default) plus a refresh token (7 days by default); refresh **rotates** the token (the old one is revoked), and logout revokes it — refresh tokens are stored only as SHA-256 hashes.
- `GET /api/v1/auth/me` returns the authenticated user; passwords are BCrypt-hashed and never exposed in responses.
- Development accounts (one per role) are seeded idempotently in the `local` and `docker` profiles — see [Installation](#installation).

**2. Event Management**

- Organizers (and admins, for their own events) create, update (`PATCH`), publish, cancel, and end events, guarded by an `EventStatus` state machine (`DRAFT → PUBLISHED → COMPLETED / CANCELED`).
- `GET /api/v1/organizers/me/events` lists the caller's events; the public catalog (`GET /api/v1/events`, `GET /api/v1/events/{id}`) is open to anyone.

**3. Ticket Categories & Promotions**

- Shared category catalog (`GET/POST /api/v1/ticket-categories`, find-or-create) for organizers/admins.
- Categories attach to an event with price and quota; promotions (percentage or fixed-amount) are managed per event — both strictly owner-scoped.

**4. Reservations, Payments & Refunds**

- Clients reserve multiple ticket lines in one request (event id in the body); stock, quota, and promotion validity/usage are enforced.
- Payment is a two-step flow under the reservation reference: initiate, then confirm with an idempotency key; success issues the tickets.
- Cancelling a reservation triggers the refund flow — there is deliberately no separate `/refunds` endpoint. Clients act only on their own reservations; admins may read any reservation/payment but never initiate or confirm a payment.

**5. Check-In & Dashboards**

- Control agents (or admins) scan ticket codes (`POST /api/v1/check-in/scan`); used or cancelled tickets are rejected.
- Organizer sales dashboard; admin overview, reservation history, and user/organizer/client lookups.

**6. Cross-Cutting**

- Layered architecture (controller → service → repository) with DTOs, MapStruct mappers, Bean Validation, and a global exception handler returning a uniform `ErrorResponse`.
- Flyway-managed schema (`V1__baseline.sql`, Hibernate `ddl-auto: validate`), scheduled expiry/completion jobs every 60 s.
- OpenAPI/Swagger UI with a declared `bearerAuth` scheme; Actuator health is public, the rest of `/actuator/**` is admin-only.
- A Postman collection and French security study notes (`docs/security/`) ship with the repo.

---

## <div id="technologies-used">💻 Technologies Used</div>

- **Java 25** / **Spring Boot 4.1.1** (WebMVC, Data JPA, Validation, Actuator)
- **Spring Security** (stateless filter chain, BCrypt, database-backed `UserDetailsService`)
- **JJWT 0.12.7** for JWT creation/verification (HS256, secret ≥ 32 bytes)
- **PostgreSQL** (driver 42.7.15; Compose image `postgres:18.6`) with **Flyway** migrations
- **Bucket4j 8.23.0** + Caffeine for per-IP auth rate limiting
- **MapStruct 1.6.3**, **Lombok**, **springdoc-openapi 3.1.1**
- **Maven** (wrapper) with Surefire, Failsafe, **JaCoCo 0.8.16**, SonarQube scanner
- **JUnit / Testcontainers** (PostgreSQL) for integration and security tests
- **Docker / Docker Compose** (app stack; the inherited Jenkins/SonarQube CI stack under `ci/` + `Jenkinsfile` is also present)
- **Postman** collection for manual end-to-end testing

---

## <div id="project-structure">📁 Project Structure</div>

```
📦 EventPro-JWT-AWS
├── ci/                           # Inherited CI stack (Jenkins + SonarQube + Mailpit + registry)
├── docs/
│   ├── deployment/AWS.md         # AWS runbook: infrastructure, systemd, secrets, redeploy
│   └── security/                 # Security study notes (FR), diagrams, cURL test guide, PDF
├── postman/
│   ├── EventPro-BearerAuth.postman_collection.json
│   ├── EventPro-AWS.postman_environment.json
│   └── EventPro-Local.postman_environment.json
├── src/
│   ├── main/
│   │   ├── java/com/eventpro/
│   │   │   ├── advice/           # GlobalExceptionHandler
│   │   │   ├── config/           # SecurityConfig, JWT/rate-limit/CORS properties, dev-account seeder, OpenAPI
│   │   │   ├── controller/       # REST controllers + ApiPaths (all routes under /api/v1)
│   │   │   ├── domain/           # CodeGenerator, EventDates, status/role enums
│   │   │   ├── dto/              # Request/response DTOs (incl. auth)
│   │   │   ├── entity/           # JPA entities (Event, Reservation, Ticket, Payment, RefreshToken, users…)
│   │   │   ├── exception/        # Typed business exceptions (400 / 404 / 409 / 500 families)
│   │   │   ├── mapper/           # MapStruct mappers
│   │   │   ├── repository/       # Spring Data JPA repositories
│   │   │   ├── scheduler/        # Reservation expiry + event completion jobs
│   │   │   ├── security/         # JwtService, JwtAuthenticationFilter, RateLimitFilter, CurrentUser, Role…
│   │   │   └── service/          # Business logic + AuthService / RefreshTokenService
│   │   └── resources/
│   │       ├── application.yaml          # Base config (datasource, JWT, CORS, rate limits)
│   │       ├── application-local.yaml    # Local profile (.env import, dev accounts, auto-create)
│   │       ├── application-docker.yaml   # Docker profile (compose DB host, secrets, dev accounts)
│   │       ├── application-prod.yaml     # Prod profile (AWS: port 8082, configtree secrets, hardened)
│   │       └── db/migration/V1__baseline.sql   # Flyway baseline schema
│   └── test/java/com/eventpro/   # Unit tests + Testcontainers ITs (incl. security matrix)
├── .env.example                  # Local-run environment template (DB, JWT_SECRET, CORS)
├── Dockerfile                    # Multi-stage API image (Temurin 25)
├── Jenkinsfile                   # Inherited declarative pipeline
├── docker-compose.yml            # API + PostgreSQL stack (Docker secrets)
├── mvnw / mvnw.cmd               # Maven wrapper
└── pom.xml
```

**Descriptions:**

- **config/SecurityConfig.java**: the single filter chain — stateless sessions, CSRF off (Bearer tokens, no cookie session), CORS from `app.cors.allowed-origins`, route rules per role, and the rate-limit/JWT filters wired in order.
- **security/**: token issuing/verification, the authentication filter, per-IP rate limiting, JSON `401`/`403` handlers, and the `CurrentUser` principal resolution controllers rely on.
- **docs/security/**: the study material behind this iteration (fundamentals → filter chain → Bearer auth → CSRF/CORS/sessions → providers/encoders), with Mermaid diagrams and a cURL access-matrix guide.

---

## <div id="architecture">🏗 Architecture & Domain Model</div>

```
HTTP client ── Authorization: Bearer <JWT>
   ▼
security/     RateLimitFilter (per-IP, Bucket4j) → JwtAuthenticationFilter →
              route authorization by role (config/SecurityConfig, stateless)
   ▼
controller/   thin REST layer under /api/v1 (ApiPaths); caller identity comes
              from the JWT principal (CurrentUser), never from the URL
   ▼
service/      business rules + ownership (anti-BOLA) checks + transactions:
              stock/quota, promotions, payment idempotency, refunds, check-in,
              AuthService / RefreshTokenService
   ▼
repository/   Spring Data JPA interfaces (derived queries + one sales projection)
   ▼
entity/       JPA entities ──► PostgreSQL (Flyway V1 baseline, Hibernate validate)

Cross-cutting: mapper/ (MapStruct entity ⇄ DTO), advice/GlobalExceptionHandler
(uniform ErrorResponse), exception/ (typed 400/404/409/500 families),
scheduler/ (60 s jobs), domain/ (code generation, date rules, enums),
springdoc OpenAPI with bearerAuth, Actuator (health public, rest admin-only).
```

**Domain entities** (JPA, `users` uses `JOINED` inheritance — one row in `users` plus one row in the subclass table; the subclass determines the role):

| Entity | Role / key relations |
| --- | --- |
| `User` → `Administrator`, `Organizer` (`organisationName`), `Client` (`phone`), `ControlAgent` | The four roles `ADMIN` / `ORGANIZER` / `CLIENT` / `AGENT_CONTROLE`; unique `email`, BCrypt `password` hash |
| `RefreshToken` | One row per issued refresh token: SHA-256 `token_hash` (unique), expiry, `revoked` flag — the raw token is never stored |
| `Event` | Owned by an organizer/admin (`owner_id`); capacity, location, start/end, sales window, `EventStatus` |
| `TicketCategory` / `EventTicketCategory` | Shared category catalog; the join entity carries `unitPrice`, `totalQuantity` (stock), `maxQuotaPerClient` for one event |
| `Promotion` | Per-event discount code: `PERCENTAGE` or `FIXED_AMOUNT`, validity dates, usage limit/count |
| `Reservation` / `ReservationLine` | Client booking addressed by a generated `reference`; lines snapshot the unit price and subtotal |
| `Payment` / `Refund` | One payment per reservation (unique), idempotency key; refunds hang off the payment |
| `Ticket` | Issued per reservation line on payment confirmation; unique scan `code` |

**State machines** (enforced in services, illegal transitions → `409`):

- `EventStatus`: `DRAFT → PUBLISHED → COMPLETED / CANCELED`
- `ReservationStatus`: `PENDING_PAYMENT → CONFIRMED / EXPIRED / CANCELED / REFUNDED`
- `PaymentStatus`: `PENDING → SUCCESS / FAILED` · `RefundStatus`: `PENDING → APPROVED / REJECTED`
- `TicketStatus`: `VALID → USED / CANCELED`

**Error contract:** uniform `ErrorResponse` JSON (`timestamp`, `status`, `error`, `message`, `path`): `400` validation, `401` unauthenticated, `403` wrong role, `404` unknown *or foreign-owned* resource, `409` state/stock/idempotency conflicts, `429` rate-limited, `500` unexpected. Lists are paginated (`PageResponse`, max page size 100).

**Pinned versions worth knowing** (from `pom.xml` / Compose / Dockerfiles): Java 25, Spring Boot 4.1.1 (embedded Tomcat 11.0.29, Spring Security), JJWT 0.12.7, Bucket4j 8.23.0 + Caffeine, Flyway (Boot-managed), PostgreSQL JDBC 42.7.15, MapStruct 1.6.3, springdoc-openapi 3.1.1, Hibernate Validator 9.1.5, JaCoCo 0.8.16, Sonar Maven plugin 5.9.0.7382, Maven 3.10.0 via the wrapper (wrapper 3.3.4, `only-script` — downloaded on first use), `eclipse-temurin:25-jdk`/`25-jre`, `postgres:18.6` (app DB), `postgres:16-alpine` (Sonar DB), `jenkins/jenkins:lts-jdk21` + Docker client 29.10.1, `sonarqube:community`, `registry:2`, `axllent/mailpit` (the last three are unpinned upstream tags).

---

## <div id="installation">📥 Getting Started (from a clean machine)</div>

Everything below uses placeholders (`<...>`) — substitute your own values. Real `.env` and `secrets/*` files are git-ignored; only the `*.example*` templates are committed. Never commit a filled-in copy, and generate a fresh JWT secret per machine/environment.

### Prerequisites

| Tool | Version | Needed for |
| --- | --- | --- |
| JDK | **25** (Temurin recommended) — check `java -version` | Local Maven runs; also bind-mounted into Jenkins for the CI stack |
| Maven | none — `./mvnw` downloads Maven **3.10.0** on first use (needs network) | Build/test/run |
| Git | any recent | Clone; Jenkins SCM polling |
| PostgreSQL | **18.6** to match Compose (any recent 16+ works locally) on `localhost:5432` | Option A only |
| Docker Engine + Compose v2 | recent — check `docker compose version` | Option B, Testcontainers tests, CI stack |
| `curl` (+ `jq` optional), `openssl` | any | Verification steps; generating the JWT secret |

Ports used across the whole project (make sure they are free): `8080` API, `5432` local PostgreSQL, `8081` Jenkins, `9000` SonarQube, `8025` Mailpit UI, `5000` Docker registry. The CI stack (Jenkins + SonarQube) wants roughly 4 GB of free RAM.

### Option A — Run locally (JDK + your PostgreSQL)

1. Clone:
   ```bash
   git clone "https://github.com/Sami-Regragui-Work/EventPro-JWT-AWS.git"
   cd EventPro-JWT-AWS
   ```
2. Make sure PostgreSQL is running and you know a login that can create databases. Either reuse the default `postgres` superuser, or create a dedicated user (placeholders — run as a PostgreSQL superuser):
   ```sql
   CREATE USER <db_user> WITH PASSWORD '<choose-a-db-password>' CREATEDB;
   -- No CREATE DATABASE needed: the local profile auto-creates it (step 4).
   -- If you prefer to pre-create it (then CREATEDB is unnecessary):
   CREATE DATABASE epa_db OWNER <db_user>;
   ```
   No local PostgreSQL? Run just the database in Docker and keep the app on the JDK:
   ```bash
   docker run -d --name eventpro-db -p 5432:5432 \
     -e POSTGRES_DB=epa_db -e POSTGRES_PASSWORD='<choose-a-db-password>' postgres:18.6
   ```
3. Create `.env` from the template and fill it in (`.env.example` documents the same keys). The JWT secret must be **at least 32 bytes** (HS256) or the app refuses to start — generate one, don't invent a short word:
   ```bash
   cp .env.example .env
   openssl rand -base64 48     # paste the output as JWT_SECRET below
   ```
   ```dotenv
   DB_USERNAME=<db_user>            # default in the template: postgres
   DB_PASSWORD=<choose-a-db-password>
   DB_NAME=epa_db                   # letters/digits/underscore only (validated at startup)
   JWT_SECRET=<generated-secret-at-least-32-bytes>
   ```
   The `local` profile (the default) imports `.env` as properties; exporting the same variables in your shell works too. Optional overrides: `JWT_ACCESS_EXPIRATION_MS` (default `900000` = 15 min), `JWT_REFRESH_EXPIRATION_MS` (default `604800000` = 7 days).
4. Start the API:
   ```bash
   ./mvnw spring-boot:run
   # or build a jar: ./mvnw -DskipTests package
   #                 java -jar target/eventpro_api-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
   ```
   On first start the `local` profile connects to the `postgres` maintenance database and creates `epa_db` if it is missing (`app.database.auto-create=true`, local only), Flyway applies the `V1__baseline.sql` schema (Hibernate only validates it — `ddl-auto: validate`), and the dev accounts are seeded (below). Wait for `Started EventproApiApplication`. Stop with `Ctrl+C`.

### Option B — Run the app stack with Docker Compose (no local JDK/PostgreSQL)

1. Clone as above, then create the two secret files the app stack needs. Write them **without a trailing newline** (`printf`, not `echo`) and lock down permissions:
   ```bash
   printf '%s' '<choose-a-db-password>' > secrets/db.password.txt
   openssl rand -base64 48 | tr -d '\n' > secrets/jwt.secret.txt   # >= 32 bytes, fresh per environment
   chmod 600 secrets/db.password.txt secrets/jwt.secret.txt
   ```
   `db.password.txt` feeds both sides (PostgreSQL `POSTGRES_PASSWORD_FILE` and the API's `spring.datasource.password` Docker secret); `jwt.secret.txt` becomes the `app.jwt.secret` Docker secret (Spring configtree import in the `docker` profile). No `.env` is read in this mode.
2. Build and start (first build downloads Maven + dependencies inside the image; needs network):
   ```bash
   docker compose up --build        # add -d to detach; then: docker compose logs -f api
   ```
   Compose starts `postgres:18.6` first, waits for its `pg_isready` healthcheck, then starts the API (`eventpro-api:dev`, profile `docker`, DB host `postgres`); Flyway migrates and the dev accounts are seeded. Database name/user are fixed in `docker-compose.yml` (`epa_db` / `postgres`); data persists in the `pgdata` volume. The database port is **not** published to the host — reach it with `docker compose exec postgres psql -U postgres -d epa_db`.
3. Stop with `docker compose down` (keeps data) or `docker compose down -v` (⚠️ deletes the database volume).

### Development accounts (seeded, `local` and `docker` profiles only)

One account per role is seeded idempotently on startup (`app.dev-accounts.enabled=true`; created only if the email does not exist yet):

| Email | Role |
| --- | --- |
| `admin@eventpro.dev` | `ADMIN` |
| `orga@eventpro.dev` | `ORGANIZER` |
| `agent@eventpro.dev` | `AGENT_CONTROLE` |
| `client@eventpro.dev` | `CLIENT` |

Their passwords are defined in `src/main/resources/application-local.yaml` / `application-docker.yaml` (`app.dev-accounts.accounts`) — look them up there; they are deliberately not repeated in this README. These are dev-only credentials: never reuse them outside local development, and disable the seeder (`app.dev-accounts.enabled=false`) in any real deployment. You can also self-register new `CLIENT`/`ORGANIZER` accounts via `POST /api/v1/auth/register` (password 8–72 chars).

### Verify it runs (smoke test)

```bash
export BASE=http://localhost:8080
export CLIENT_PASSWORD='<dev-client-password-from-application-local.yaml>'

curl -s $BASE/actuator/health                       # {"status":"UP"} (public)
curl -s "$BASE/api/v1/events"                       # public catalog -> 200 (empty at first)
curl -s -o /dev/null -w '%{http_code}\n' $BASE/api/v1/auth/me        # no token -> 401

# Log in as the seeded client -> { accessToken, refreshToken, expiresIn, tokenType }
LOGIN=$(curl -s -X POST $BASE/api/v1/auth/login -H 'Content-Type: application/json' \
  -d "{\"email\":\"client@eventpro.dev\",\"password\":\"$CLIENT_PASSWORD\"}")
echo "$LOGIN"
export ACCESS=$(printf '%s' "$LOGIN" | jq -r .accessToken)          # or copy accessToken by hand
export REFRESH=$(printf '%s' "$LOGIN" | jq -r .refreshToken)

curl -s -H "Authorization: Bearer $ACCESS" $BASE/api/v1/auth/me     # -> 200, the client profile
curl -s -H "Authorization: Bearer $ACCESS" $BASE/api/v1/clients/me  # -> 200
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $ACCESS" $BASE/api/v1/admin/dashboard  # wrong role -> 403

# Refresh rotates the pair; reusing the old refresh token -> 401; logout revokes -> 204
curl -s -X POST $BASE/api/v1/auth/refresh -H 'Content-Type: application/json' \
  -d "{\"refreshToken\":\"$REFRESH\"}"
```

⚠️ Login is rate-limited to 5 attempts/minute per IP — a few typo'd passwords earn a `429` (with `Retry-After`); wait a minute instead of retrying in a loop.

**Useful URLs:**

| URL | Purpose |
| --- | --- |
| `http://localhost:8080/api/v1/...` | REST API |
| `http://localhost:8080/swagger-ui/index.html` | Swagger UI (use **Authorize** with an access token from login) |
| `http://localhost:8080/v3/api-docs` | OpenAPI document (declares the `bearerAuth` scheme) |
| `http://localhost:8080/actuator/health` | Health check (public; other `/actuator/**` is `ADMIN`-only) |

**Configuration reference** (`src/main/resources/application*.yaml`): profiles are `local` (default; `.env` import, DB host `localhost`, auto-create on, Flyway baseline-on-migrate for pre-Flyway dev databases), `docker` (configtree secrets, DB host `postgres`, auto-create off) and `prod` (AWS: port 8082, `DB_URL`/`DB_USERNAME` env vars, configtree secrets in `/etc/eventpro/secrets/`, Swagger and dev seeder off); `local`/`docker` seed the dev accounts, `prod` does not. Overridable values: `DB_USERNAME` / `DB_PASSWORD` / `DB_NAME`, `JWT_SECRET`, `JWT_ACCESS_EXPIRATION_MS`, `JWT_REFRESH_EXPIRATION_MS`, `CORS_ALLOWED_ORIGINS` (comma-separated list, default `http://localhost:4200`), `app.database.host` / `app.database.port` (point these at any reachable PostgreSQL, e.g. a managed instance — see [AWS Deployment](#aws-deployment)), `SPRING_PROFILES_ACTIVE`, and `server.port` if `8080` is taken (`--server.port=8082`). Rate limits live under `app.rate-limit.*` (login 5/min, refresh 10/min, register 5/hour).

**Manual testing:** import postman/EventPro-BearerAuth.postman_collection.json plus both environment files. Local: select EventPro-Local, start the app, skip the Register requests, run the four logins in 00 - Authentication, then the folders in order. AWS: select EventPro-AWS, set baseUrl to http://<EC2_PUBLIC_IP>:8082 and strong client/organizer passwords in Postman only (never commit them), run the two Register requests once (prod seeds no dev accounts; only CLIENT/ORGANIZER can self-register), log in as client and organizer, then run folders 01, 02, 03 and optionally 06 — 04 Agent and 05 Admin are local-only. `docs/security/tests-curl.md` documents the full T01–T13 access matrix, refresh rotation, and BOLA checks in cURL form (adapt its passwords to placeholders/your profile file as above).

**Option C — Run the CI stack (Jenkins/SonarQube/registry/Mailpit):** full step-by-step in [CI/CD Pipeline](#cicd-pipeline) below.

---

## <div id="api-endpoints">🔌 API Endpoints</div>

All routes are under `/api/v1`. "Own" means the resource must belong to the authenticated caller (foreign resources answer `404`).

**Authentication**

| Method | Route | Allowed |
| --- | --- | --- |
| `POST` | `/api/v1/auth/register` | anyone (role `CLIENT` or `ORGANIZER`) |
| `POST` | `/api/v1/auth/login` | anyone |
| `POST` | `/api/v1/auth/refresh` | anyone (valid refresh token; rotates it) |
| `POST` | `/api/v1/auth/logout` | anyone (revokes the refresh token) |
| `GET` | `/api/v1/auth/me` | any authenticated user |

**Events, ticket categories & promotions**

| Method | Route | Allowed |
| --- | --- | --- |
| `GET` | `/api/v1/events`, `/api/v1/events/{id}` | anyone |
| `POST` | `/api/v1/events` | `ORGANIZER`, `ADMIN` (becomes owner) |
| `GET` | `/api/v1/organizers/me/events` | `ORGANIZER` |
| `PATCH` | `/api/v1/events/{id}` | `ORGANIZER` (own), `ADMIN` (own) |
| `POST` | `/api/v1/events/{id}/publish` · `/cancel` · `/end` | `ORGANIZER` (own), `ADMIN` (own) |
| `GET` / `POST` | `/api/v1/events/{id}/ticket-categories` | `ORGANIZER` (own), `ADMIN` (own) |
| `PATCH` / `DELETE` | `/api/v1/events/{id}/ticket-categories/{categoryId}` | `ORGANIZER` (own), `ADMIN` (own) |
| `GET` / `POST` | `/api/v1/events/{id}/promotions` | `ORGANIZER` (own), `ADMIN` (own) |
| `DELETE` | `/api/v1/events/{id}/promotions/{promotionId}` | `ORGANIZER` (own), `ADMIN` (own) |
| `GET` / `POST` | `/api/v1/ticket-categories` | `ORGANIZER`, `ADMIN` |

**Reservations, payments & check-in**

| Method | Route | Allowed |
| --- | --- | --- |
| `POST` | `/api/v1/reservations` (`eventId` in body) | `CLIENT` |
| `GET` | `/api/v1/reservations/{reference}` | `CLIENT` (own), `ADMIN` (any) |
| `POST` | `/api/v1/reservations/{reference}/cancel` | `CLIENT` (own), `ADMIN` |
| `POST` | `/api/v1/reservations/{reference}/payment` | `CLIENT` (own) |
| `POST` | `/api/v1/reservations/{reference}/payment/confirm` | `CLIENT` (own) |
| `GET` | `/api/v1/reservations/{reference}/payment` | `CLIENT` (own), `ADMIN` (read-only) |
| `POST` | `/api/v1/check-in/scan` | `AGENT_CONTROLE`, `ADMIN` |

**Profiles, dashboards & admin**

| Method | Route | Allowed |
| --- | --- | --- |
| `GET` | `/api/v1/organizers/me` | `ORGANIZER` |
| `GET` | `/api/v1/organizers/me/dashboard/sales` | `ORGANIZER` |
| `GET` | `/api/v1/clients/me` | `CLIENT` |
| `GET` | `/api/v1/admin/dashboard` | `ADMIN` |
| `GET` | `/api/v1/admin/dashboard/reservations` | `ADMIN` |
| `GET` | `/api/v1/admin/users` | `ADMIN` |
| `GET` | `/api/v1/admin/organizers/{id}` | `ADMIN` |
| `GET` | `/api/v1/admin/clients/{id}` | `ADMIN` |
| `GET` | `/actuator/health` | anyone (other `/actuator/**`: `ADMIN`) |

---

## <div id="security">🔐 Security</div>

- **Authentication**: JWT access tokens (15 min default, `JWT_ACCESS_EXPIRATION_MS`) from `POST /api/v1/auth/login`, sent as `Authorization: Bearer <token>`. Sessions are stateless (`SessionCreationPolicy.STATELESS`); CSRF is disabled because credentials travel in a header and no cookie session exists.
- **Refresh tokens**: opaque, 64 random bytes, stored as SHA-256 hashes, 7-day default lifetime (`JWT_REFRESH_EXPIRATION_MS`), **rotated on every use** and revocable via logout.
- **Passwords**: BCrypt hashes on the `users` table; users are database-backed through `DatabaseUserDetailsService` (single source of truth, so every authenticated account has a database id for ownership checks) rather than an in-memory user store.
- **Roles**: `ADMIN`, `ORGANIZER`, `AGENT_CONTROLE`, `CLIENT` — one role per account, derived from the JPA subclass.
- **Ownership (BOLA)**: owner-scoped routes never take an owner id from the path; the caller id comes from the authenticated principal and services compare it with the resource owner. Foreign resources answer **404** (hidden) rather than 403. Admins follow the same ownership rule on events (no bypass) and cannot create an event on behalf of an organizer.
- **Rate limiting** (per client IP, Bucket4j): login 5/min, refresh 10/min, register 5/hour — over the limit returns `429` with `Retry-After`.
- **Error contract**: `401` with `WWW-Authenticate: Bearer realm="EventPro"` and the project `ErrorResponse` JSON (`timestamp`, `status`, `error`, `message`, `path`); `403` JSON for authenticated-but-forbidden; unknown user and wrong password produce identical bodies (no user enumeration).
- **CORS**: allowed origins come from `app.cors.allowed-origins` (default `http://localhost:4200`, overridable with `CORS_ALLOWED_ORIGINS`) with `Authorization` and `Content-Type`; exposes `WWW-Authenticate`.
- **Secrets**: JWT secret and DB password come from `.env` locally, from Docker secret files under Compose, and from configtree secret files (`/etc/eventpro/secrets/`) in prod — never committed, never environment variables in prod.

---

## <div id="aws-deployment">☁️ AWS Deployment</div>

Deployed in **eu-north-1** (Europe, Stockholm):

| Piece | Configuration |
|---|---|
| Compute | EC2 `t3.micro`, Amazon Linux 2023, Amazon Corretto 25 |
| App | Spring Boot JAR in `/opt/eventpro`, systemd service `eventpro`, port **8082**, JVM `-Xms256m -Xmx512m`, `Restart=on-failure` |
| Database | RDS PostgreSQL, `db.t4g.micro`, **public access off**, encryption at rest, automated backups |
| Network | App security group: SSH 22 from the admin IP only, 8082 public. RDS security group: 5432 **only from the app security group** |
| Config | `prod` profile; non-secrets in `/etc/eventpro.env` (root-owned, `640`): `SPRING_PROFILES_ACTIVE`, `DB_URL` (`sslmode=require`), `DB_USERNAME`, JWT expirations, `CORS_ALLOWED_ORIGINS` |
| Secrets | Secret **files** via Spring configtree (`/etc/eventpro/secrets/spring.datasource.password`, `app.jwt.secret`), owned by the `eventpro` service user, mode `600` — passwords are never environment variables |
| Hardening | Swagger/OpenAPI disabled in prod (404), no stack traces or error messages in responses, dev-account seeder off, dedicated no-shell service user |

Verified in production: register `201` → login `200` → logout `204`;
`/v3/api-docs` and `/swagger-ui.html` return `404`.

**Full runbook:** [docs/deployment/AWS.md](docs/deployment/AWS.md) — infrastructure provisioning, host setup, systemd unit, secrets/env files, build/deploy, verification, and current deviations from the brief.

**Quick redeploy:** `JAVA_HOME=~/.jdks/temurin-25.0.5.1 ./mvnw clean verify` → `./mvnw -DskipTests package` → `scp target/eventpro_api-0.0.1-SNAPSHOT.jar <host>:~/` → move to `/opt/eventpro/`, `chown eventpro:eventpro` → `sudo systemctl restart eventpro` → `journalctl -u eventpro -f`.

---

## <div id="cicd-pipeline">🚀 CI/CD Pipeline</div>

This iteration inherits the full local CI/CD setup: a declarative `Jenkinsfile` plus the `ci/` Compose stack (Jenkins, SonarQube, Mailpit, local registry). The pipeline ends at **publishing the Docker image**; the AWS deployment above is a manual systemd redeploy, not a Jenkins stage.

Jenkins polls SCM every ~2 minutes (`pollSCM('H/2 * * * *')`), concurrent builds are disabled, builds time out after 30 minutes, and the last 20 builds are kept. Stages, in order:

| # | Stage | What it does |
| --- | --- | --- |
| 1 | **Test (unit + integration)** | `./mvnw -B -ntp clean verify` — Surefire unit tests + Failsafe `*IT` integration tests (incl. the security matrix) on Testcontainers PostgreSQL |
| 2 | **Sonar analysis** | `./mvnw sonar:sonar` inside `withSonarQubeEnv('sonarqube')`, waiting for the quality gate (`sonar.qualitygate.wait=true`, 300 s timeout) — a red gate fails the build |
| 3 | **Coverage** | Publishes the JaCoCo report (`target/*.exec` against `target/classes` / `src/main/java`) in Jenkins |
| 4 | **Package** | Archives `target/*.jar` as a fingerprinted build artifact |
| 5 | **Docker image** | Builds `localhost:5000/eventpro-api:<7-char commit SHA>` from the multi-stage `Dockerfile` (Temurin 25 JDK → JRE-only runtime) |
| 6 | **Publish image** | Pushes the SHA tag and `latest` to the local registry |

Post actions: JUnit results (Surefire + Failsafe) are always published; an unsuccessful build emails via the Email Extension plugin (delivered to Mailpit locally); the workspace is cleaned up. Note the published image still needs `secrets/db.password.txt` + `secrets/jwt.secret.txt` (Option B above) to run — secrets are never baked into the image.

### Running the CI infrastructure locally

`ci/docker-compose.yml` (Compose project `eventpro-ci`); Jenkins is configured as code (`ci/jenkins/casc.yaml`, mounted read-only) — no setup wizard, no click-ops for users, credentials, the JDK tool, Sonar, or mail.

| Service | Image | Host port | Role |
| --- | --- | --- | --- |
| `jenkins` | custom (`ci/jenkins/Dockerfile`: Jenkins LTS on JDK 21, 18 pinned plugins from `plugins.txt`, Docker client 29.10.1) | `8081` (`JENKINS_HTTP_PORT`) | Pipeline controller/agent (2 executors); builds use the bind-mounted host JDK 25 (`temurin-25` tool); talks to the host Docker daemon via the mounted socket |
| `sonarqube` | `sonarqube:community` | `9000` (`SONAR_HTTP_PORT`) | Static analysis + quality gate; project key `eventpro-api` (from `pom.xml`) |
| `sonar-init` | `sonarqube:community` | — | One-shot: waits for Sonar UP, then changes the factory admin password to your secret (idempotent) |
| `sonar-db` | `postgres:16-alpine` | — (internal only) | SonarQube database `sonarqube_db`, user `sonarqube` |
| `mailpit` | `axllent/mailpit` | `8025` (UI); SMTP `1025` internal only | Catches pipeline failure emails (Jenkins mailer + email-ext pre-pointed at `mailpit:1025` in `casc.yaml`) |
| `registry` | `registry:2` | `5000` | Local Docker registry receiving `eventpro-api:<sha>` + `latest` |

**Step 1 — Host pre-configuration.**

- A **JDK 25 directory on the host** is bind-mounted into Jenkins at `/opt/jdk-25`. Compose defaults to `~/.jdks/temurin-25.0.5` and refuses to create the path (`create_host_path: false`), so install Temurin 25 there or pass `JAVA_HOME=<path-to-jdk-25>` when starting the stack.
- Jenkins needs the host **Docker group id** for the mounted `/var/run/docker.sock` (default `986`): `getent group docker | cut -d: -f3`, pass as `DOCKER_GID` if it differs. ⚠️ Socket access is effectively host-root — local/trusted use only.
- On Linux, SonarQube typically needs `vm.max_map_count >= 262144` on the host (`sysctl vm.max_map_count`; raise with `sudo sysctl -w vm.max_map_count=262144` if Sonar exits with a bootstrap error).
- Free ports `8081`, `9000`, `8025`, `5000` (or override `JENKINS_HTTP_PORT` / `SONAR_HTTP_PORT`).

**Step 2 — Create the secret files** (under `secrets/`, git-ignored, `.example` templates alongside; `printf '%s'` — no trailing newline — then `chmod 600`):

| File | What it is | How to produce it |
| --- | --- | --- |
| `secrets/jenkins.password.txt` | Jenkins admin password (user id from `JENKINS_ADMIN_ID`, default `admin`) | `printf '%s' '<choose-a-jenkins-password>' > secrets/jenkins.password.txt` |
| `secrets/sonar.db.password.txt` | Sonar's PostgreSQL user password | `printf '%s' '<choose-a-sonar-db-password>' > secrets/sonar.db.password.txt` |
| `secrets/sonar.admin.password.txt` | SonarQube `admin` password (applied by `sonar-init` on first boot) | `printf '%s' '<choose-a-sonar-admin-password>' > secrets/sonar.admin.password.txt` |
| `secrets/sonar.token.txt` | Sonar analysis token for Jenkins (credential id `sonar-token`) | Placeholder now, real token in Step 4: `printf '%s' 'placeholder-replace-me' > secrets/sonar.token.txt` |
| `secrets/github_deploy_key` | SSH private key for cloning (credential id `github-deploy-key`, user `git`) | `ssh-keygen -t ed25519 -f secrets/github_deploy_key -N ''`; add the `.pub` as a **read-only deploy key** on GitHub. The file must exist even for HTTPS clones — Compose/JCasC declare it unconditionally |
| `secrets/db.password.txt`, `secrets/jwt.secret.txt` | App-stack secrets (Option B above), not used by CI itself | See Option B |

**Step 3 — Start the stack** (first start pulls/builds images; SonarQube needs a few minutes to turn healthy):

```bash
JAVA_HOME=<path-to-jdk-25> DOCKER_GID=<docker-group-id> \
  docker compose -f ci/docker-compose.yml up --build -d
docker compose -f ci/docker-compose.yml ps        # sonarqube (healthy), sonar-init exited 0
docker compose -f ci/docker-compose.yml logs -f jenkins sonarqube sonar-init
```

URLs: Jenkins `http://localhost:8081` · SonarQube `http://localhost:9000` · Mailpit `http://localhost:8025` · Registry `http://localhost:5000`.

**Step 4 — SonarQube first login + analysis token.** Log in at `http://localhost:9000` as `admin` with `secrets/sonar.admin.password.txt` (the factory default was already replaced by `sonar-init`). Generate a token (avatar → **My Account → Security → Generate Token**), store it, and recreate Jenkins so JCasC reloads the `sonar-token` credential:

```bash
printf '%s' '<paste-sonar-token>' > secrets/sonar.token.txt
chmod 600 secrets/sonar.token.txt
docker compose -f ci/docker-compose.yml up -d --force-recreate jenkins
```

The `eventpro-api` Sonar project and its quality gate appear with the first analysis; adjust conditions under **Administration → Quality Gates** if the built-in default is not what you want.

**Step 5 — Create the Jenkins job** (JCasC configures the controller, but deliberately no job): log in at `http://localhost:8081` as `admin` with `secrets/jenkins.password.txt` → **New Item → Pipeline** (e.g. `eventpro-api`) → Definition *Pipeline script from SCM*, SCM *Git*, Repository URL = SSH form (`git@github.com:<owner>/<repo>.git`) with Credentials `github-deploy-key` (or HTTPS + no credentials for a public repo), Branch = the branch containing the `Jenkinsfile` (e.g. `*/main`), Script Path = `Jenkinsfile`. Save and **Build Now** once — that registers the `pollSCM` trigger; afterwards new commits build automatically (~2 min polling).

**Step 6 — Verify outputs:**

```bash
curl -s http://localhost:5000/v2/_catalog                    # {"repositories":["eventpro-api"]}
curl -s http://localhost:5000/v2/eventpro-api/tags/list      # <7-char-sha> and latest
curl -s http://localhost:9000/api/system/status              # {"status":"UP",...}
```

A green Jenkins build shows the stage view, JUnit results, JaCoCo trend, and the archived jar; a red build's email lands in Mailpit (`http://localhost:8025`, to `dev@eventpro.local`). **Stop/reset:** `docker compose -f ci/docker-compose.yml down` keeps volumes; `down -v` ⚠️ wipes Jenkins job, Sonar history/token, and registry images (redo Steps 4–5).

---

## <div id="testing">🧪 Testing</div>

```bash
./mvnw test                                   # unit tests only (Surefire, *Test) — no Docker needed
./mvnw -Dtest=<TestClassName> test            # a single unit test class
./mvnw clean verify                           # unit + integration tests (Failsafe, *IT)
./mvnw -Dit.test=<ITClassName> verify         # a single integration test class
./mvnw -DskipTests package                    # build the jar only: target/eventpro_api-0.0.1-SNAPSHOT.jar
```

Integration tests use **Testcontainers**: Docker must be running and reachable, and the first run pulls the PostgreSQL test image (random host ports, throwaway containers — your dev database and `.env` are not touched). Test-only settings are injected by `pom.xml` (database auto-create off, dev-account seeder off, a test JWT secret, rate limits raised so the suite doesn't throttle itself), so no local configuration is needed to run the tests. The suite (64 test files) covers the domain and service rules plus the security layer specifically: the route authorization matrix, ownership/BOLA behavior, JWT end-to-end and filter registration, refresh-token rotation, rate limiting, the `401`/`403` error contract, password non-exposure, and the dev-account seeder.

Reports after a run: Surefire `target/surefire-reports/`, Failsafe `target/failsafe-reports/`, JaCoCo HTML/XML at `target/site/jacoco/` (unit) and `target/site/jacoco-it/` (integration). To run Sonar analysis by hand against the local CI stack (the pipeline normally does this):

```bash
./mvnw clean verify sonar:sonar \
  -Dsonar.host.url=http://localhost:9000 \
  -Dsonar.token=<sonar-token>          # placeholder — the token from CI Step 4; never commit it
# project key/name (eventpro-api / EventPro API) and JaCoCo/JUnit report paths come from pom.xml
```

---

## <div id="troubleshooting">🧯 Troubleshooting & Pitfalls</div>

**App refuses to start: JWT secret missing/too short.** `JWT_SECRET` (local) or `secrets/jwt.secret.txt` (Compose) must be at least 32 bytes for HS256. Generate with `openssl rand -base64 48`. Changing the secret later invalidates every outstanding access token (users just log in again); refresh tokens are opaque hashes and survive, but treat the secret as per-environment and never commit it.

**App won't start / can't connect to the database (local run).** PostgreSQL must be up on `localhost:5432` first; the `local` profile auto-creates `epa_db` only if the `.env` user can connect to the `postgres` maintenance database and holds `CREATEDB` (or the database already exists). `DB_NAME` must match `[A-Za-z_][A-Za-z0-9_]*`. Verify credentials with `psql -h localhost -U <db_user> -d postgres`.

**Flyway/Hibernate validation errors on an existing database.** Schema is Flyway-managed (`V1__baseline.sql`) and Hibernate runs `ddl-auto: validate` — it will not create or fix tables. The `local` profile sets `baseline-on-migrate: true` so a pre-Flyway dev database that already matches V1 is baselined instead of recreated; a database whose schema *differs* from V1 fails validation. Use a fresh `epa_db` (drop/recreate it, ⚠️ data loss) rather than hand-editing tables.

**Changed a secret file and now login/DB auth fails.** PostgreSQL applies `POSTGRES_PASSWORD_FILE` only when the `pgdata` volume is first initialized — after that, editing `secrets/db.password.txt` desynchronizes the API from the stored password (fix inside PostgreSQL with `ALTER USER`, restore the old file value, or `docker compose down -v` ⚠️). The same first-init rule applies to `sonar.db.password.txt` in the CI stack. Also write all secret files with `printf '%s'` (no trailing newline — it becomes part of the value) and `chmod 600`.

**`401` everywhere / token rejected.** Access tokens live 15 minutes by default — log in again or use the refresh token (which rotates: the old one is dead after one use, and logout revokes it). Send the header exactly as `Authorization: Bearer <accessToken>`; the refresh token is *not* accepted as a Bearer token. A `403` means authenticated but wrong role; a `404` on your own-looking resource usually means it belongs to someone else (ownership hiding). Repeated failed logins trigger the per-IP rate limit (`429` + `Retry-After`, login 5/min) — wait instead of retrying.

**Dev accounts don't log in.** They are seeded only in the `local`/`docker` profiles and only if the email doesn't already exist — if you previously registered e.g. `client@eventpro.dev` yourself, the seeder leaves your account (and your password) untouched. Passwords are in `application-local.yaml` / `application-docker.yaml`, not in this README. In any non-dev deployment set `app.dev-accounts.enabled=false` and don't rely on these accounts.

**Port already in use.** `8080` (app), `5432` (local PostgreSQL), `8081`/`9000`/`8025`/`5000` (CI stack). Override with `--server.port=<port>`, `JENKINS_HTTP_PORT`, or `SONAR_HTTP_PORT` — note `casc.yaml` hard-codes the Jenkins URL as `http://localhost:8081/`. CORS only allows origins configured in `app.cors.allowed-origins` / `CORS_ALLOWED_ORIGINS` (default `http://localhost:4200`); a frontend on another origin will be blocked by the browser even though `curl` works.

**CI stack: Jenkins won't start / pipeline `docker` steps fail.** The host JDK 25 bind mount (`JAVA_HOME`, default `~/.jdks/temurin-25.0.5`, `create_host_path: false`) must exist or Compose errors; socket permission errors mean `DOCKER_GID` doesn't match the host `docker` group (`getent group docker | cut -d: -f3`).

**CI stack: SonarQube exits/never healthy, or `sonar-init` fails.** Check host `vm.max_map_count` (≥ 262144 on Linux) and RAM (`docker compose -f ci/docker-compose.yml logs sonarqube`); first boot takes minutes. "Neither password works" from `sonar-init` means `sonar.admin.password.txt` changed after the volume was initialized — change it in the Sonar UI with the old password, or reset volumes (`down -v` ⚠️). Sonar analysis `401` in the pipeline means `secrets/sonar.token.txt` is still the placeholder or revoked: regenerate the token, rewrite the file, and `up -d --force-recreate jenkins` so JCasC reloads it.

**Pipeline doesn't trigger on push.** No webhook — Jenkins polls SCM every ~2 minutes, and only after the job's first manual **Build Now** registers the `pollSCM` trigger. Check the job branch spec and, for SSH clones, that the `github-deploy-key` public half is a read-only deploy key on the repo. Registry `localhost:5000` needs no TLS (loopback); renaming it means updating `REGISTRY` in the `Jenkinsfile` too.

**Tests hang / containers won't start.** Testcontainers needs a reachable Docker daemon (`docker info` as your user); first `verify` pulls images and downloads Maven/dependencies (network + time). Unit tests (`./mvnw test`) need neither Docker nor a database, and test settings (incl. a test JWT secret and raised rate limits) are injected by `pom.xml` — no `.env` required.

---

## <div id="performance-criteria">⚙️ Performance Criteria</div>

- No route is reachable beyond its role: route rules in the filter chain, ownership checks in services, and an integration-test matrix proving both.
- Stolen-token blast radius is bounded: 15-minute access tokens, rotating single-use refresh tokens stored hashed, logout revocation, and rate-limited auth endpoints.
- Business rules (stock, quotas, promotion validity, payment idempotency, cancellation/refund windows, ticket reuse) are enforced in the service layer and covered by integration tests against real PostgreSQL.
- Schema is versioned with Flyway and validated by Hibernate; secrets are injected via environment/Docker secrets, never committed.
- The API is self-documenting (Swagger UI with Bearer authorization) and manually testable end to end via the shipped Postman collection.

---

## <div id="author">👤 Author</div>

Sami Regragui
EventPro ticketing API — JWT security iteration (stateless Bearer auth, role + ownership authorization, refresh-token rotation, rate limiting).

---

## <div id="license">📄 License</div>

Educational and open for internal/professional/commercial adaptation with this README attached.

---

**Tech stack:** Java 25 | Spring Boot 4.1.1 | Spring Security | JJWT | Spring Data JPA | PostgreSQL | Flyway | Bucket4j | MapStruct | springdoc-openapi | Maven | JUnit/Testcontainers | JaCoCo | Jenkins | SonarQube | Docker
**Goal:** A rule-driven event-ticketing API where authentication, role authorization, and ownership checks are implemented — and test-proven — at every layer.
