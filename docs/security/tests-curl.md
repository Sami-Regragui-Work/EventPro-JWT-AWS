# EventPro security tests with cURL

All routes are under `/api/v1`. Authentication is a JWT Bearer access token; the API is stateless (no cookie, no CSRF token).
The JWT secret must be at least 32 bytes: export `JWT_SECRET` before starting the app, otherwise it refuses to start.
Start the app locally first:

```bash
./mvnw spring-boot:run
# or
java -jar target/eventpro_api-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
```

Export the variables used below and obtain one access token per role:

```bash
export BASE=http://localhost:8080
export ADMIN_EMAIL='admin@eventpro.dev';  export ADMIN_PASSWORD='Admin@123'
export ORGA_EMAIL='orga@eventpro.dev';    export ORGA_PASSWORD='Orga@123'
export AGENT_EMAIL='agent@eventpro.dev';  export AGENT_PASSWORD='Agent@123'
export CLIENT_EMAIL='client@eventpro.dev'; export CLIENT_PASSWORD='Client@123'

login() {
  curl -s -X POST "$BASE/api/v1/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$1\",\"password\":\"$2\"}" | jq -r .accessToken
}

export ADMIN_TOKEN=$(login "$ADMIN_EMAIL" "$ADMIN_PASSWORD")
export ORGA_TOKEN=$(login "$ORGA_EMAIL" "$ORGA_PASSWORD")
export AGENT_TOKEN=$(login "$AGENT_EMAIL" "$AGENT_PASSWORD")
export CLIENT_TOKEN=$(login "$CLIENT_EMAIL" "$CLIENT_PASSWORD")
```

## JWT login / refresh / logout

Login returns a 15-minute access token and an opaque 7-day refresh token. Only a SHA-256 hash of the refresh token is stored, and each refresh rotates the token (the reused one is rejected).

```bash
# Login -> 200: accessToken, refreshToken, expiresIn, tokenType
curl -s -X POST "$BASE/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d '{"email":"client@eventpro.dev","password":"Client@123"}'

# Keep both tokens
LOGIN=$(curl -s -X POST "$BASE/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d '{"email":"client@eventpro.dev","password":"Client@123"}')
export ACCESS=$(printf '%s' "$LOGIN" | jq -r .accessToken)
export REFRESH=$(printf '%s' "$LOGIN" | jq -r .refreshToken)

# Bearer access token authenticates a protected route -> 200
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $ACCESS" "$BASE/api/v1/auth/me"

# Refresh -> 200 with a new pair
export NEW_REFRESH=$(curl -s -X POST "$BASE/api/v1/auth/refresh" -H 'Content-Type: application/json' \
  -d "{\"refreshToken\":\"$REFRESH\"}" | jq -r .refreshToken)

# Reusing the rotated refresh token -> 401
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/api/v1/auth/refresh" \
  -H 'Content-Type: application/json' -d "{\"refreshToken\":\"$REFRESH\"}"

# Logout revokes the current refresh token -> 204
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/api/v1/auth/logout" \
  -H 'Content-Type: application/json' -d "{\"refreshToken\":\"$NEW_REFRESH\"}"

# Refreshing after logout -> 401
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/api/v1/auth/refresh" \
  -H 'Content-Type: application/json' -d "{\"refreshToken\":\"$NEW_REFRESH\"}"

# Wrong password (unknown email behaves the same) -> 401, no user enumeration
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/api/v1/auth/login" \
  -H 'Content-Type: application/json' -d '{"email":"client@eventpro.dev","password":"Wrong@123"}'

# Too many login attempts from the same IP -> 429 with Retry-After
for i in $(seq 1 7); do
  curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/api/v1/auth/login" \
    -H 'Content-Type: application/json' -d '{"email":"client@eventpro.dev","password":"Wrong@123"}'
done
```

## Access matrix (T01 - T13)

Each command prints the HTTP status so it can be compared with the expected value.

```bash
# T01 anonymous can list events -> 200
curl -s -o /dev/null -w '%{http_code}\n' "$BASE/api/v1/events"

# T02 identity without a token -> 401
curl -s -o /dev/null -w '%{http_code}\n' "$BASE/api/v1/auth/me"

# T03 wrong password at login -> 401
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/api/v1/auth/login" \
  -H 'Content-Type: application/json' -d '{"email":"client@eventpro.dev","password":"Wrong@123"}'

# T04 unknown user at login -> 401
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/api/v1/auth/login" \
  -H 'Content-Type: application/json' -d '{"email":"ghost@eventpro.dev","password":"Whatever@123"}'

# T05 client identity -> 200
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $CLIENT_TOKEN" "$BASE/api/v1/auth/me"

# T06 organizer creates an event -> 201
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $ORGA_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"title":"cURL event","location":"Main hall","startDate":"2030-06-01T18:00:00Z","salesOpeningDate":"2030-01-01T00:00:00Z","salesClosingDate":"2030-05-31T18:00:00Z","capacity":100}' \
  "$BASE/api/v1/events"

# T07 client creates an event -> 403
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $CLIENT_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"title":"forbidden","location":"Main hall","startDate":"2030-06-01T18:00:00Z","salesOpeningDate":"2030-01-01T00:00:00Z","salesClosingDate":"2030-05-31T18:00:00Z","capacity":100}' \
  "$BASE/api/v1/events"

# T08 client creates a reservation -> 201 (replace EVENT_ID / CATEGORY_ID, see below)
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $CLIENT_TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{\"eventId\":$EVENT_ID,\"reservationLines\":[{\"eventTicketCategoryId\":$CATEGORY_ID,\"quantity\":1}]}" \
  "$BASE/api/v1/reservations"

# T09 organizer creates a reservation -> 403
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $ORGA_TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{\"eventId\":$EVENT_ID,\"reservationLines\":[{\"eventTicketCategoryId\":$CATEGORY_ID,\"quantity\":1}]}" \
  "$BASE/api/v1/reservations"

# T10 agent scans a ticket -> 200 (replace TICKET_CODE)
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $AGENT_TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{\"code\":\"$TICKET_CODE\"}" \
  "$BASE/api/v1/check-in/scan"

# T11 client scans a ticket -> 403
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $CLIENT_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"code":"whatever"}' \
  "$BASE/api/v1/check-in/scan"

# T12 admin overview -> 200
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $ADMIN_TOKEN" "$BASE/api/v1/admin/dashboard"

# T13 organizer overview -> 403
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $ORGA_TOKEN" "$BASE/api/v1/admin/dashboard"
```

## Prepare data for T08 - T10

```bash
# 1. Organizer creates an event and keeps its id
EVENT_ID=$(curl -s -H "Authorization: Bearer $ORGA_TOKEN" -H 'Content-Type: application/json' \
  -d '{"title":"cURL event","location":"Main hall","startDate":"2030-06-01T18:00:00Z","salesOpeningDate":"2020-01-01T00:00:00Z","salesClosingDate":"2030-05-31T18:00:00Z","capacity":100}' \
  "$BASE/api/v1/events" | sed -E 's/.*"id":([0-9]+).*/\1/')
echo "EVENT_ID=$EVENT_ID"

# 2. Attach a ticket category and keep its id
CATEGORY_ID=$(curl -s -H "Authorization: Bearer $ORGA_TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"Standard","unitPrice":50.00,"totalQuantity":100,"maxQuotaPerClient":4}' \
  "$BASE/api/v1/events/$EVENT_ID/ticket-categories" | sed -E 's/.*"id":([0-9]+).*/\1/')
echo "CATEGORY_ID=$CATEGORY_ID"

# 3. Publish the event
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $ORGA_TOKEN" -X POST "$BASE/api/v1/events/$EVENT_ID/publish"

# 4. Client reserves, pays and confirms; then read the ticket codes from the payment response
REFERENCE=$(curl -s -H "Authorization: Bearer $CLIENT_TOKEN" -H 'Content-Type: application/json' \
  -d "{\"eventId\":$EVENT_ID,\"reservationLines\":[{\"eventTicketCategoryId\":$CATEGORY_ID,\"quantity\":1}]}" \
  "$BASE/api/v1/reservations" | sed -E 's/.*"reference":"([^"]+)".*/\1/')
echo "REFERENCE=$REFERENCE"

IDEMPOTENCY=$(curl -s -H "Authorization: Bearer $CLIENT_TOKEN" -X POST "$BASE/api/v1/reservations/$REFERENCE/payment" \
  | sed -E 's/.*"idempotencyKey":"([^"]+)".*/\1/')
echo "IDEMPOTENCY=$IDEMPOTENCY"

curl -s -H "Authorization: Bearer $CLIENT_TOKEN" -H 'Content-Type: application/json' \
  -d "{\"idempotencyKey\":\"$IDEMPOTENCY\"}" \
  "$BASE/api/v1/reservations/$REFERENCE/payment/confirm"
```

Ticketed codes are returned by the confirmation flow (tickets are issued on confirmation); copy one into `TICKET_CODE`.

## Ownership / BOLA checks

Register two accounts that own nothing used below:

```bash
SUFFIX=$(date +%s)
OTHER_ORGA_EMAIL="other-orga-$SUFFIX@eventpro.dev"
OTHER_CLIENT_EMAIL="other-client-$SUFFIX@eventpro.dev"

curl -s -o /dev/null -X POST "$BASE/api/v1/auth/register" -H 'Content-Type: application/json' \
  -d "{\"name\":\"Other Organizer\",\"email\":\"$OTHER_ORGA_EMAIL\",\"password\":\"Other@123\",\"role\":\"ORGANIZER\",\"organisationName\":\"Other Org\"}"
curl -s -o /dev/null -X POST "$BASE/api/v1/auth/register" -H 'Content-Type: application/json' \
  -d "{\"name\":\"Other Client\",\"email\":\"$OTHER_CLIENT_EMAIL\",\"password\":\"Other@123\",\"role\":\"CLIENT\"}"

export OTHER_ORGA_TOKEN=$(login "$OTHER_ORGA_EMAIL" 'Other@123')
export OTHER_CLIENT_TOKEN=$(login "$OTHER_CLIENT_EMAIL" 'Other@123')
```

```bash
# The organizer who owns EVENT_ID can list its categories -> 200
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $ORGA_TOKEN" "$BASE/api/v1/events/$EVENT_ID/ticket-categories"

# Another organizer gets 404 (not 403): the resource is hidden
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $OTHER_ORGA_TOKEN" "$BASE/api/v1/events/$EVENT_ID/ticket-categories"

# A client who does not own REFERENCE gets 404 on read / payment / cancel
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $OTHER_CLIENT_TOKEN" "$BASE/api/v1/reservations/$REFERENCE"
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $OTHER_CLIENT_TOKEN" "$BASE/api/v1/reservations/$REFERENCE/payment"
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $OTHER_CLIENT_TOKEN" -X POST "$BASE/api/v1/reservations/$REFERENCE/cancel"

# The admin can read a client reservation and its payment (P5), but cannot initiate a payment
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $ADMIN_TOKEN" "$BASE/api/v1/reservations/$REFERENCE"
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $ADMIN_TOKEN" "$BASE/api/v1/reservations/$REFERENCE/payment"
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $ADMIN_TOKEN" -X POST "$BASE/api/v1/reservations/$REFERENCE/payment"
```

## Error contract

```bash
# 401: WWW-Authenticate + JSON body
curl -si "$BASE/api/v1/auth/me"

# 403: authenticated but not allowed
curl -si -H "Authorization: Bearer $CLIENT_TOKEN" "$BASE/api/v1/admin/dashboard"

# Public detail is open, sub-resources are not
curl -s -o /dev/null -w '%{http_code}\n' "$BASE/api/v1/events/$EVENT_ID"          # 200
curl -s -o /dev/null -w '%{http_code}\n' "$BASE/api/v1/events/$EVENT_ID/promotions" # 401 (anonymous)
```

Both 401 bodies are identical for an absent token and an invalid token (no user enumeration); only `timestamp` differs.

## Swagger

```bash
curl -s "$BASE/v3/api-docs" | head -c 400
```

The document declares the `bearerAuth` HTTP Bearer scheme; use the Swagger UI **Authorize** button with an access token from `POST /api/v1/auth/login`.
