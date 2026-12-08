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
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`
- `JWT_SECRET` (Base64-encoded random key, at least 32 bytes)
- `JWT_REFRESH_EXPIRATION_MS` (refresh-token absolute lifetime in milliseconds; default 2592000000)
- `CORS_ALLOWED_ORIGINS` (comma-separated exact frontend origins, e.g. `https://app.example.com`; no wildcard)
- `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`
- `EMAIL_VERIFICATION_URL` (public HTTPS frontend verification page)
- `PASSWORD_RESET_URL` (public HTTPS frontend password reset page)

Optional tuning variables include `JWT_EXPIRATION_MS`, `AUTH_RATE_LIMIT_MAX_REQUESTS`,
`AUTH_RATE_LIMIT_WINDOW_MS`, the SMTP flags, and the Hikari pool settings.

## 2. Apply database migrations first

The application uses `spring.jpa.hibernate.ddl-auto=validate`. It does not create or
modify production tables. Before deployment, apply the reviewed migrations for the
existing `students` table, `app_users`, `email_verified` and
`email_verification_tokens`, `password_reset_tokens`, `refresh_tokens`, and
`student_audit_events`. Use a separate migration identity for DDL and a least-privilege
runtime account. See [Database Security](DATABASE_SECURITY.md) and
[Authentication](AUTHENTICATION.md) for the email verification migration SQL and required grants.

Do not start the container until migrations are complete and the runtime account has
the required grants.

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

Use these endpoints in your orchestrator or reverse proxy health checks. Metrics at
`/actuator/metrics` require an ADMIN bearer token; aggregate metrics centrally for
multi-instance deployments.

## 6. Update and rollback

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

## 7. Production checklist

- [ ] Replace all example secrets and keep `.env` out of source control.
- [ ] Rotate any database credential that was ever committed to Git history.
- [ ] Use a dedicated runtime DB account with least-privilege grants.
- [ ] Apply and verify schema migrations before app startup.
- [ ] Configure a verified SMTP sender, HTTPS email-verification frontend, and HTTPS password-reset frontend.
- [ ] Configure refresh-token absolute expiry and secure client-side refresh-token storage.
- [ ] Configure refresh-token expiry and ensure clients store refresh tokens in a secure platform-protected location.
- [ ] Set exact HTTPS frontend origins in `CORS_ALLOWED_ORIGINS`; verify preflight requests from each frontend.
- [ ] Enable HTTPS at a trusted reverse proxy and restrict direct app-port access.
- [ ] Configure trusted proxy headers only when traffic can reach the app through that proxy.
- [ ] Keep Actuator metrics private and configure centralized logs, metrics, and alerts.
- [ ] Back up the database and test restoration and rollback procedures.
- [ ] Pin and scan production images; rebuild regularly for base-image security updates.
- [ ] Configure external secret management, certificate renewal, and incident response.

The Compose file is a deployment baseline, not a substitute for infrastructure review.
Set resource limits, network policies, TLS, backups, and monitoring to match the target
environment and expected workload.
