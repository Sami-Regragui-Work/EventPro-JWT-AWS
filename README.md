# EventPro API

Spring Boot REST API for event management: organizers publish events, clients reserve and pay for tickets, agents scan tickets at the door, and administrators get an overview. Access is protected with JWT Bearer tokens and role-based authorization, including ownership checks on every owner-scoped resource.

## Stack

- Java 25, Spring Boot 4.1
- Spring Security 7 (JWT Bearer, stateless)
- Spring Data JPA + PostgreSQL
- springdoc-openapi (Swagger UI)
- Testcontainers for integration tests

## Run locally

Requirements: JDK 25, PostgreSQL on `localhost:5432`, database `epa_db` (the local profile creates the schema when `app.database.auto-create=true`).

```bash
./mvnw spring-boot:run
# or build once then run the jar
./mvnw -DskipTests package
java -jar target/eventpro_api-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
```

Useful URLs:

| URL | Purpose |
| --- | --- |
| `http://localhost:8080/api/v1/...` | REST API |
| `http://localhost:8080/swagger-ui/index.html` | Swagger UI (use **Authorize** with a dev account) |
| `http://localhost:8080/v3/api-docs` | OpenAPI document |
| `http://localhost:8080/actuator/health` | Health check (public) |

Configuration lives in `src/main/resources/application.yaml`; the `local` profile (`application-local.yaml`) enables schema creation and the dev account seeder. The `docker` profile (`application-docker.yaml`) does the same for the compose stack.

## Development accounts (`local` and `docker` profiles)

| Email | Password | Role |
| --- | --- | --- |
| `admin@eventpro.dev` | `Admin@123` | `ADMIN` |
| `orga@eventpro.dev` | `Orga@123` | `ORGANIZER` |
| `agent@eventpro.dev` | `Agent@123` | `AGENT_CONTROLE` |
| `client@eventpro.dev` | `Client@123` | `CLIENT` |

The seeder is enabled by `app.dev-accounts.enabled=true` and is idempotent: it creates the account only when the email does not exist yet.

## Running with Docker

The compose stack builds the API image and starts PostgreSQL:

```bash
docker compose up --build
```

The API is on `http://localhost:8080` (profile `docker`); the database password is read from `secrets/db.password.txt` and the JWT secret from `secrets/jwt.secret.txt` (both mounted as Docker secrets, never through `.env`). The development accounts above are seeded on first start — they are dev-only, do not reuse these credentials in production.

## Security

- **Authentication**: JWT access tokens (15 min) obtained from `POST /api/v1/auth/login`, sent as `Authorization: Bearer <token>`. Refresh tokens rotate on use; sessions are stateless (`SessionCreationPolicy.STATELESS`) and CSRF is disabled because no cookie session exists.
- **Passwords**: BCrypt hashes stored on `users.password`.
- **Roles**: `ADMIN`, `ORGANIZER`, `AGENT_CONTROLE`, `CLIENT` (single role per account, derived from the JPA subclass).
- **Rate limiting**: login 5/min, refresh 10/min, register 5/hour per client IP; over the limit returns `429` with `Retry-After`.
- **Ownership (BOLA)**: owner-scoped routes do not take an owner id from the path. The caller id comes from the authenticated principal, and services compare it with the resource owner. Foreign resources answer **404** (hidden) rather than 403.
  - Organizers can only update/publish/cancel/end their own events, and only manage their own event ticket categories and promotions. Admin follows the same rule on events (no bypass).
  - Clients can only read, pay and cancel their own reservations. Admin can read client reservations and payments (never initiate/confirm a payment).
- **Errors**:
  - `401` with `WWW-Authenticate: Bearer realm="EventPro"` and the project `ErrorResponse` JSON body (`timestamp`, `status`, `error`, `message`, `path`).
  - `403` JSON body for authenticated but forbidden requests.
  - Unknown user and wrong password produce identical bodies (no user enumeration).
- **CORS**: allows `http://localhost:4200` (Angular dev) with `Authorization` and `Content-Type`; exposes `WWW-Authenticate`.
- **Swagger**: public UI/document, with a declared `bearerAuth` HTTP Bearer scheme.

### Route summary (`/api/v1`)

| Capability | Route | Allowed |
| --- | --- | --- |
| List / detail published events | `GET /events`, `GET /events/{id}` | anyone |
| Create event | `POST /events` | `ORGANIZER`, `ADMIN` (own) |
| My events | `GET /organizers/me/events` | `ORGANIZER` |
| Update / publish / cancel / end | `PATCH /events/{id}`, `POST /events/{id}/publish\|cancel\|end` | `ORGANIZER` (own), `ADMIN` (own) |
| Event ticket categories | `GET/POST /events/{id}/ticket-categories`, `PATCH/DELETE /events/{id}/ticket-categories/{categoryId}` | `ORGANIZER` (own), `ADMIN` (own) |
| Promotions | `GET/POST /events/{id}/promotions`, `DELETE /events/{id}/promotions/{promotionId}` | `ORGANIZER` (own), `ADMIN` (own) |
| Category catalog | `GET/POST /ticket-categories` | `ORGANIZER`, `ADMIN` |
| Organizer profile + sales | `GET /organizers/me`, `GET /organizers/me/dashboard/sales` | `ORGANIZER` |
| Client profile | `GET /clients/me` | `CLIENT` |
| Create reservation | `POST /reservations` (`eventId` in the body) | `CLIENT` |
| Read / cancel reservation | `GET /reservations/{reference}`, `POST /reservations/{reference}/cancel` | `CLIENT` (own), `ADMIN` (read any) |
| Payments | `POST /reservations/{reference}/payment`, `POST /reservations/{reference}/payment/confirm`, `GET /reservations/{reference}/payment` | `CLIENT` (own); `ADMIN` can only read |
| Check-in | `POST /check-in/scan` | `AGENT_CONTROLE`, `ADMIN` |
| Current user | `GET /auth/me` | any authenticated |
| Admin overview | `GET /admin/dashboard` | `ADMIN` |
| Admin reservation history | `GET /admin/dashboard/reservations` | `ADMIN` |
| Admin users/profiles | `GET /admin/users`, `GET /admin/organizers/{id}`, `GET /admin/clients/{id}` | `ADMIN` |
| Health | `GET /actuator/health` | anyone |
| Other actuator endpoints | `/actuator/**` | `ADMIN` |

### Deviations from the original security brief

- **Section 4.2 — users are database-backed.** The brief suggests an `InMemoryUserDetailsManager`; this project loads users from the `users` table through `DatabaseUserDetailsService` instead. Reason: a single source of truth, so an authenticated account always has a database row and an id. Controllers and ownership checks need that id (`CurrentUser.id()`), and in-memory users would need a parallel identity map.
- **Payments and refunds live under their reservation** (`/reservations/{reference}/payment[/confirm]`), matching the existing domain. Publishing stays `POST /events/{id}/publish`.
- **No `/refunds` endpoint**: cancelling a reservation triggers the refund; refunds are not exposed as a separate resource.
- **Admin cannot create an event on behalf of an organizer**: an event always has an owner; admin-created events belong to the admin.

## Tests

Unit tests:

```bash
./mvnw test
```

Full build (unit + integration; integration tests use Testcontainers, so Docker is required):

```bash
./mvnw clean verify
```

The suite covers the authorization matrix (one test per route rule), ownership/BOLA, the 401/403 error contract, password non-exposure, and the security building blocks (`Role`, `EventProUserDetails`, `DatabaseUserDetailsService`, dev-account binding/seeding).

## Tooling

- Postman collection: `postman/EventPro-BearerAuth.postman_collection.json` — import it, start the app, run the four logins in `00 - Authentication`, then run the folders in order (public → organizer → client → agent → admin).
- cURL test guide: `docs/security/tests-curl.md` — the T01–T13 access matrix, data setup, ownership checks and error contract.
