# AWS Deployment Runbook

EventPro API is deployed in **eu-north-1** (Stockholm) on EC2, backed by a
private RDS PostgreSQL instance. This runbook documents the infrastructure,
host setup, configuration, deployment, and verification steps.

## Architecture

| Piece | Configuration |
|---|---|
| Compute | EC2 `t3.micro`, Amazon Linux 2023, Amazon Corretto 25 |
| App | Spring Boot JAR in `/opt/eventpro`, systemd service `eventpro`, port **8082**, JVM `-Xms256m -Xmx512m`, `Restart=on-failure` |
| Database | RDS PostgreSQL, `db.t4g.micro`, **public access off**, encryption at rest, automated backups |
| Network | App security group: SSH 22 from the admin IP only, 8082 public. RDS security group: 5432 **only from the app security group** |
| Config | `prod` profile; non-secrets in `/etc/eventpro.env` (root-owned, `640`): `SPRING_PROFILES_ACTIVE`, `DB_URL` (`sslmode=require`), `DB_USERNAME`, JWT expirations, `CORS_ALLOWED_ORIGINS` |
| Secrets | Secret **files** via Spring configtree (`/etc/eventpro/secrets/spring.datasource.password`, `app.jwt.secret`), owned by the `eventpro` service user, mode `600` — passwords are never environment variables |
| Hardening | Swagger/OpenAPI disabled in prod (404), no stack traces or error messages in responses, dev-account seeder off, dedicated no-shell service user |

## 1. Provision AWS resources

1. VPC with a public subnet for EC2 and private subnets for RDS.
2. RDS PostgreSQL (`db.t4g.micro` or equivalent) in the private subnets, not
   publicly accessible, encryption at rest enabled, automated backups enabled.
   Create the application database and user.
3. RDS security group: allow TCP 5432 only from the EC2 app security group
   (reference the group, not an IP).
4. EC2 `t3.micro`, Amazon Linux 2023, in the public subnet. App security
   group: SSH 22 from the admin IP only, and 8082 for the API (see
   [Current deviations](#current-deviations)).
5. Install Java 25 on the host:
   ```bash
   sudo dnf install -y java-25-amazon-corretto-headless
   ```

## 2. Host setup

```bash
sudo useradd --system --no-create-home --shell /usr/sbin/nologin eventpro
sudo install -d -o eventpro -g eventpro /opt/eventpro
```

### Non-secret environment file

Create `/etc/eventpro.env` as `root:root`, mode `640`:

```dotenv
SPRING_PROFILES_ACTIVE=prod
SERVER_PORT=8082
DB_URL=jdbc:postgresql://<rds-endpoint>:5432/<db>?sslmode=require
DB_USERNAME=<db-user>
JWT_ACCESS_EXPIRATION_MS=900000
JWT_REFRESH_EXPIRATION_MS=604800000
CORS_ALLOWED_ORIGINS=<frontend-origin>
```

`CORS_ALLOWED_ORIGINS` is a comma-separated list of exact browser origins. If
it is unset, the application keeps the previous local default
(`http://localhost:4200`), so existing deployments continue to start.

### Secret files

Configtree maps files in `/etc/eventpro/secrets/` to properties:

```bash
sudo install -d -m 700 -o eventpro -g eventpro /etc/eventpro/secrets

printf '%s' '<db-password>' | sudo tee /etc/eventpro/secrets/spring.datasource.password >/dev/null
printf '%s' '<jwt-secret-at-least-32-bytes>' | sudo tee /etc/eventpro/secrets/app.jwt.secret >/dev/null

sudo chown eventpro:eventpro /etc/eventpro/secrets/*
sudo chmod 600 /etc/eventpro/secrets/*
```

Use `printf '%s'` without a trailing newline. Never commit secret files.

### systemd unit

`/etc/systemd/system/eventpro.service`:

```ini
[Unit]
Description=EventPro API
After=network-online.target
Wants=network-online.target

[Service]
User=eventpro
Group=eventpro
EnvironmentFile=/etc/eventpro.env
ExecStart=/usr/bin/java -Xms256m -Xmx512m -jar /opt/eventpro/eventpro_api-0.0.1-SNAPSHOT.jar
Restart=on-failure
RestartSec=10
NoNewPrivileges=true
PrivateTmp=true

[Install]
WantedBy=multi-user.target
```

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now eventpro
```

## 3. Build and deploy

Run the full test suite locally or in CI first, then build the JAR with JDK 25:

```bash
JAVA_HOME=~/.jdks/temurin-25.0.5.1 ./mvnw clean verify
./mvnw -DskipTests package
```

Copy and restart:

```bash
scp target/eventpro_api-0.0.1-SNAPSHOT.jar <host>:~/
ssh <host>
sudo install -o eventpro -g eventpro -m 644 ~/eventpro_api-0.0.1-SNAPSHOT.jar /opt/eventpro/
sudo systemctl restart eventpro
journalctl -u eventpro -f
```

Wait for `Started EventproApiApplication` / Tomcat on 8082.

## 4. Verify

```bash
BASE=http://<host>:8082   # or https://<domain> once Nginx/TLS is enabled

curl -s $BASE/actuator/health                  # {"status":"UP"}
curl -s -o /dev/null -w '%{http_code}\n' $BASE/v3/api-docs      # 404
curl -s -o /dev/null -w '%{http_code}\n' $BASE/swagger-ui.html  # 404

# Protected route without a token -> 401 + WWW-Authenticate: Bearer realm="EventPro"
curl -si $BASE/api/v1/auth/me

# Production flow verified after deployment:
# register 201 -> login 200 -> logout 204
```

For CORS, send an `OPTIONS` preflight with the configured
`CORS_ALLOWED_ORIGINS` origin and confirm `Access-Control-Allow-Origin`;
an unlisted origin must not receive it.

## Current deviations

- **Java 25 / Spring Boot 4** instead of the brief's Java 17 / Spring Boot
  3.2.5 baseline.
- **Secret files** via configtree instead of secrets in the environment file.
- **Artifact name** remains `eventpro_api-0.0.1-SNAPSHOT.jar` (brief's open
  J2 decision was `1.0.0`).
- **Network/TLS**: the current deployment exposes port 8082 directly with no
  Nginx or TLS on 443. The brief target is Nginx terminating HTTPS on 443,
  proxying to `127.0.0.1:8082`, with 8082 closed in the security group. If
  hardening, set up and verify 443 first, then remove the public 8082 rule.
- **CORS**: origins are now read from `app.cors.allowed-origins` /
  `CORS_ALLOWED_ORIGINS`. Set it to the frontend origin on the EC2 instance
  and restart the service after redeploying this change.
