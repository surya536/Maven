# Production Deployment

This guide builds and runs the Student API as a non-root Docker container. It assumes
MySQL is already provisioned separately and that a trusted reverse proxy or platform
load balancer terminates HTTPS.

## 1. Prepare production secrets

From the `student` directory, copy `.env.example` to `.env` and replace every
placeholder with environment-specific values. Never commit `.env`.

Generate a JWT key:

```bash
openssl rand -base64 32
```

Use a unique key for each environment and store it in a secrets manager. Set a strong
database password and configure a TLS-verified MySQL JDBC URL. The database host in
`DB_URL` must be reachable from the container network.

Required variables:
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (least-privilege runtime account)
- `FLYWAY_DB_URL`, `FLYWAY_DB_USERNAME`, `FLYWAY_DB_PASSWORD` (separate migration account with reviewed DDL privileges)
- `JWT_SECRET` (Base64-encoded random key, at least 32 bytes)
- `JWT_REFRESH_EXPIRATION_MS` (refresh-token absolute lifetime in milliseconds; default 2592000000)
- `CORS_ALLOWED_ORIGINS` (comma-separated exact frontend origins, e.g. `https://app.example.com`; no wildcard)
- `REDIS_PASSWORD` (long random secret for the private Redis service used by authentication rate limiting)
- `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`
- `EMAIL_VERIFICATION_URL` (public HTTPS frontend verification page)
- `PASSWORD_RESET_URL` (public HTTPS frontend password reset page)

Optional tuning variables include `JWT_EXPIRATION_MS`, `REDIS_HOST`, `REDIS_PORT`,
`AUTH_RATE_LIMIT_MAX_REQUESTS`, `AUTH_RATE_LIMIT_WINDOW_MS`, the SMTP flags, and
the Hikari pool settings.

## 2. Apply database migrations first

Flyway applies versioned SQL migrations from `classpath:db/migration` at application
startup, using the separate `FLYWAY_DB_*` migration identity. Hibernate remains
configured with `ddl-auto=validate` and checks the resulting schema; it never creates
or alters production tables.

For a new empty database, Flyway applies V1–V4 automatically. For an existing database
that already has the complete schema represented by V1–V4, perform the documented
one-time Flyway baseline at version 4 before starting this release. Do not baseline an
incomplete or unknown schema. Follow [Database Migrations](DATABASE_MIGRATIONS.md)
for the exact checks and commands.

Keep `DB_*` credentials restricted to application DML. Give `FLYWAY_DB_*` credentials
only the DDL and schema-history privileges required for migrations. Do not start the
container until the database has been migrated/baselined and the runtime grants are
verified.

## 3. Build and start

```bash
cd student
cp .env.example .env
# Edit .env and replace all placeholders before continuing.
docker compose build
docker compose up -d
docker compose ps
docker compose logs --tail=100 student-api
```

The Compose configuration:
- Starts a private Redis 7 service with password authentication, persistence, a health check,
  and resource limits; Redis has no published host port.
- Waits for Redis health before starting the API.
- Shares the Redis-backed authentication request counters across API replicas that use
  the same Redis instance and namespace.
- Builds a multi-stage Java 17 image.
- Runs the application as UID/GID 10001, not root.
- Drops Linux capabilities and prevents privilege escalation.
- Uses a read-only root filesystem with a restricted temporary filesystem.
- Applies container memory, CPU, and process limits.
- Binds the application port to `127.0.0.1`, not every network interface.

The API is available locally at `http://127.0.0.1:8081`. Put a trusted reverse proxy
in front of it, configure HTTPS with valid certificates, and allow inbound traffic to
the application port only from that proxy. Do not expose Actuator metrics publicly.

## 4. CORS and response security headers

Set `CORS_ALLOWED_ORIGINS` to the exact browser origins that host the frontend.
Include the scheme and port when applicable, with comma separation for multiple
frontends. Do not include paths or trailing slashes, and never use `*`. Production
configuration requires this variable explicitly.

The API allows only the required HTTP methods and request headers, does not enable
credentialed cross-origin requests, and exposes the request correlation ID header.
The security filter chain also sends anti-framing, strict referrer-policy, and
restrictive Permissions-Policy headers. Keep HTTPS termination at the trusted proxy.

## 5. Health and readiness

- `GET /actuator/health` reports application health without component details.
- `GET /actuator/health/liveness` is the process liveness probe.
- `GET /actuator/health/readiness` is the readiness probe and includes readiness
  indicators configured by Spring Boot.

The authentication rate limiter uses an atomic Redis `INCR` plus first-request `PEXPIRE`
script, so concurrent API instances share the same per-client, per-auth-endpoint fixed
window. Client addresses are SHA-256 hashed before being used in Redis keys; raw IP
addresses are not stored as Redis key components. Redis is required for auth write
endpoints: if it is unavailable, those requests fail closed with HTTP 503 rather than
silently bypassing throttling. Keep Redis private, password protected, and reachable
only from the API and approved operators.

Use these endpoints in your orchestrator or reverse proxy health checks. Metrics at
`/actuator/metrics` and `/actuator/prometheus` require an ADMIN bearer token; never
expose either endpoint publicly. The Prometheus registry exports application request
counts, request-duration histograms, authentication rate-limit rejections, and
standard JVM/Spring metrics. See [Monitoring and Alerting](monitoring/ALERT_RUNBOOK.md)
for the scrape configuration, alert rules, and incident runbook.

Prometheus scraping requires a dedicated service-account JWT with ADMIN access. JWTs
expire, so a secret manager or sidecar must rotate the credentials file used by
Prometheus before expiry. Do not commit the token or deploy a static, expiring token.
For multi-instance deployments, scrape every instance and aggregate metrics centrally.

## 6. Structured logs and central collection

The application writes one structured JSON event per line to stdout using Logback.
Events include a UTC timestamp, severity, logger, thread, message, service name,
active profile, and the validated `requestId` MDC field when a request is active.
Request-completion events include method, path (never the query string), HTTP status,
and duration in milliseconds.

The request filter never logs request bodies, query parameters, Authorization
headers, JWTs, refresh tokens, passwords, email verification tokens, or reset tokens.
Keep this allowlist approach when adding new log statements: do not log DTOs, headers,
credentials, token values, SQL bind parameters, or raw exception messages from
untrusted input. Exception stack traces may be emitted for server-side failures, so
review exception messages before adding them to logs.

The container should ship stdout/stderr through its platform log driver or a trusted
collector (for example, Fluent Bit or the cloud provider's native agent) to a
centralized, access-controlled log platform. Configure retention, encryption in
transit/at rest, restricted access, alerting, and cost controls there. Avoid writing
application log files inside the read-only container filesystem.

Tune application verbosity with `APP_LOG_LEVEL` (default `INFO`) and framework
verbosity with `FRAMEWORK_LOG_LEVEL` (default `WARN`). Keep production at INFO or
WARN unless a time-limited diagnostic change is approved. Do not enable DEBUG logging
for authentication, HTTP headers, SQL bind values, or mail clients in production.

Use `X-Request-ID` from the API response to correlate an individual request across
the API and downstream services. Only safe 1–64 character IDs are accepted from
callers; invalid values are replaced with a generated UUID. Preserve this field in
the collector's parsed JSON event and propagate it to trusted downstream services.

## 7. Update and rollback

Build a new immutable image for each reviewed release, deploy it to a staging
environment, run smoke tests, then promote the exact image digest to production.
Keep the previous known-good image available for rollback. Database migrations must
be backward-compatible with the application versions involved in a rollback.

```bash
docker compose down
docker compose up -d --build
docker compose logs --tail=100 -f student-api
```

Do not delete persistent database storage during an application rollback.

## 8. Production checklist

- [ ] Replace all example secrets and keep `.env` out of source control.
- [ ] Rotate any database credential that was ever committed to Git history.
- [ ] Use a dedicated runtime DB account with least-privilege DML grants.
- [ ] Configure separate protected Flyway migration credentials and baseline existing schemas at V4 only after full schema verification.
- [ ] Apply and verify schema migrations before app startup.
- [ ] Configure a verified SMTP sender, HTTPS email-verification frontend, and HTTPS password-reset frontend.
- [ ] Configure refresh-token absolute expiry and secure client-side refresh-token storage.
- [ ] Configure refresh-token expiry and ensure clients store refresh tokens in a secure platform-protected location.
- [ ] Set exact HTTPS frontend origins in `CORS_ALLOWED_ORIGINS`; verify preflight requests from each frontend.
- [ ] Enable HTTPS at a trusted reverse proxy and restrict direct app-port access.
- [ ] Configure trusted proxy headers only when traffic can reach the app through that proxy.
- [ ] Keep Redis private, password protected, backed up as appropriate, and restricted to API/operations network access.
- [ ] Configure a strong unique `REDIS_PASSWORD` through secret management; never commit it.
- [ ] Verify authentication endpoints return HTTP 503 if Redis is unavailable and recover normally after Redis returns.
- [ ] Keep Actuator metrics private and configure centralized JSON log collection, metrics, and alerts.
- [ ] Set production log levels to INFO/WARN and verify that tokens, credentials, request bodies, and query strings are not logged.
- [ ] Back up the database and test restoration and rollback procedures.
- [ ] Pin and scan production images; rebuild regularly for base-image security updates.
- [ ] Configure external secret management, certificate renewal, and incident response.

The Compose file is a deployment baseline, not a substitute for infrastructure review.
Set resource limits, network policies, TLS, backups, and monitoring to match the target
environment and expected workload.

## 9. Automated releases and production deployment

For versioned image publishing, digest signing, SBOM/provenance attestations, and
an approval-gated deployment workflow, follow [Release and Deployment Automation](RELEASE_DEPLOYMENT.md).

Local Compose development continues to build `student-api:local` by default.
The production workflow sets `STUDENT_API_IMAGE` to the reviewed GHCR release
image, pulls that image, and starts the service with `--no-build`. Production
hosts must be authenticated to GHCR with a dedicated read-only package credential.

Production deployment is manual and protected by the GitHub `production`
Environment. Configure its required reviewers and SSH secrets before using the
workflow. A deployment is considered successful only after the readiness endpoint
responds successfully; the workflow attempts to restore the previous image if
the new release does not become ready.
