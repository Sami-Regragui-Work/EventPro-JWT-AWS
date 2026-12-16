# 🎟️ EventPro API — JWT Security

A Spring Boot REST API for event ticketing — organizers publish events, clients reserve and pay for tickets, control agents scan tickets at the door, and administrators get an overview — secured end to end with stateless JWT Bearer authentication, role-based authorization, and ownership (anti-BOLA) checks on every owner-scoped resource, with rotating refresh tokens, login rate limiting, and a full security test matrix.

---

## 📋 Table of Contents

- [Overview](#overview)
- [Key Features](#key-features)
- [Technologies Used](#technologies-used)
- [Project Structure](#project-structure)
- [Installation](#installation)
- [API Endpoints](#api-endpoints)
- [Security](#security)
- [Testing](#testing)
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

> ☁️ **About "AWS" in the repository name:** this codebase contains **no AWS SDK, infrastructure-as-code, or cloud deployment configuration** — no EC2/RDS/S3 provisioning is included. The API runs against PostgreSQL locally or via Docker Compose; pointing it at an externally hosted PostgreSQL (for example a managed instance) is a matter of overriding `app.database.host`/`port` and the `DB_USERNAME`/`DB_PASSWORD` credentials, but that provisioning itself lives outside this repository.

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
├── docs/security/                # Security study notes (FR), diagrams, cURL test guide, PDF
├── postman/
│   └── EventPro-BearerAuth.postman_collection.json
├── src/
│   ├── main/
│   │   ├── java/com/eventpro/
│   │   │   ├── advice/           # GlobalExceptionHandler
│   │   │   ├── config/           # SecurityConfig, JWT/rate-limit properties, dev-account seeder, OpenAPI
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
│   │       ├── application.yaml          # Base config (datasource, JWT, rate limits)
│   │       ├── application-local.yaml    # Local profile (.env import, dev accounts, auto-create)
│   │       ├── application-docker.yaml   # Docker profile (compose DB host, secrets, dev accounts)
│   │       └── db/migration/V1__baseline.sql   # Flyway baseline schema
│   └── test/java/com/eventpro/   # Unit tests + Testcontainers ITs (incl. security matrix)
├── .env.example                  # Local-run environment template (DB + JWT_SECRET)
├── Dockerfile                    # Multi-stage API image (Temurin 25)
├── Jenkinsfile                   # Inherited declarative pipeline
├── docker-compose.yml            # API + PostgreSQL stack (Docker secrets)
├── mvnw / mvnw.cmd               # Maven wrapper
└── pom.xml
```

**Descriptions:**

- **config/SecurityConfig.java**: the single filter chain — stateless sessions, CSRF off (Bearer tokens, no cookie session), CORS for the Angular dev origin, route rules per role, and the rate-limit/JWT filters wired in order.
- **security/**: token issuing/verification, the authentication filter, per-IP rate limiting, JSON `401`/`403` handlers, and the `CurrentUser` principal resolution controllers rely on.
- **docs/security/**: the study material behind this iteration (fundamentals → filter chain → Bearer auth → CSRF/CORS/sessions → providers/encoders), with Mermaid diagrams and a cURL access-matrix guide.

---

## <div id="installation">📥 Installation</div>

**Requirements:**

- JDK 25 (local Maven runs; the wrapper downloads Maven itself)
- PostgreSQL on `localhost:5432` for local runs — or Docker + Docker Compose
- Docker (required for the Testcontainers integration tests)
- A JWT secret of at least 32 bytes (256 bits) for HS256

**Option A — Run locally:**

1. Clone the repository
   ```bash
   git clone "https://github.com/Sami-Regragui-Work/EventPro-JWT-AWS.git"
   cd EventPro-JWT-AWS
   ```
2. Create your `.env` from the template (`DB_USERNAME`, `DB_PASSWORD`, `DB_NAME`, `JWT_SECRET` — generate a fresh secret, never commit it)
   ```bash
   cp .env.example .env
   ```
3. Start the API (`local` profile by default; it can auto-create the `epa_db` database and seeds the dev accounts)
   ```bash
   ./mvnw spring-boot:run
   # or: ./mvnw -DskipTests package && java -jar target/eventpro_api-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
   ```

**Option B — Run with Docker Compose:**

1. Create the secret files expected by `docker-compose.yml`: `secrets/db.password.txt` and `secrets/jwt.secret.txt` (git-ignored; `.example` templates are provided). Docker reads secrets from these files, never from `.env`.
2. Build and start the stack
   ```bash
   docker compose up --build
   ```

**Useful URLs:**

| URL | Purpose |
| --- | --- |
| `http://localhost:8080/api/v1/...` | REST API |
| `http://localhost:8080/swagger-ui/index.html` | Swagger UI (use **Authorize** with a dev account's token) |
| `http://localhost:8080/v3/api-docs` | OpenAPI document |
| `http://localhost:8080/actuator/health` | Health check (public) |

**Development accounts (`local` and `docker` profiles only):** one seeded account per role — `admin@eventpro.dev` (`ADMIN`), `orga@eventpro.dev` (`ORGANIZER`), `agent@eventpro.dev` (`AGENT_CONTROLE`), `client@eventpro.dev` (`CLIENT`). Their passwords are defined in `application-local.yaml` / `application-docker.yaml`; the seeder (`app.dev-accounts.enabled=true`) is idempotent and creates an account only if the email does not exist yet. These are dev-only credentials — never reuse them outside local development, and disable the seeder in any real deployment.

**Manual testing:** import `postman/EventPro-BearerAuth.postman_collection.json`, start the app, run the four logins in `00 - Authentication`, then the folders in order (public → organizer → client → agent → admin). `docs/security/tests-curl.md` documents the T01–T13 access matrix in cURL form.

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
- **CORS**: allows `http://localhost:4200` (Angular dev) with `Authorization` and `Content-Type`, exposes `WWW-Authenticate`.
- **Secrets**: JWT secret and DB password come from `.env` locally and from Docker secret files under Compose — never committed.

---

## <div id="testing">🧪 Testing</div>

```bash
./mvnw test          # unit tests only (Surefire)
./mvnw clean verify  # unit + integration tests (Failsafe; Docker required for Testcontainers)
```

The suite (64 test files) covers the domain and service rules plus the security layer specifically: the route authorization matrix, ownership/BOLA behavior, JWT end-to-end and filter registration, refresh-token rotation, rate limiting, the `401`/`403` error contract, password non-exposure, and the dev-account seeder. JaCoCo coverage is produced during `verify`; the inherited `Jenkinsfile`/`ci/` stack can run the same build with SonarQube analysis and Docker image publishing as in the CI/CD iteration.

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

**Tech stack:** Java 25 | Spring Boot 4.1.1 | Spring Security | JJWT | Spring Data JPA | PostgreSQL | Flyway | Bucket4j | MapStruct | springdoc-openapi | Maven | JUnit/Testcontainers | Docker
**Goal:** A rule-driven event-ticketing API where authentication, role authorization, and ownership checks are implemented — and test-proven — at every layer.
