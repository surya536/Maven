# Authentication and JWT Setup

## What is implemented

- Public registration: `POST /api/auth/register`
- Email verification: `POST /api/auth/verify-email` (single-use token, 24-hour expiry)
- Resend verification: `POST /api/auth/resend-verification` (generic response to reduce account enumeration)
- Public login: `POST /api/auth/login` (verified accounts only)
- BCrypt password hashing
- Stateless JWT bearer authentication for protected endpoints
- Role-based authorization: `ROLE_USER` can read student records; `ROLE_ADMIN` can create, update, and delete
- Short-lived access JWTs (one hour by default) plus opaque rotating refresh tokens (30-day absolute session lifetime by default)
- Per-client rate limiting for login, registration, verification, password recovery, refresh, and logout endpoints
- Every self-registered account receives `ROLE_USER`; clients cannot assign roles
- Swagger UI advertises the HTTP Bearer JWT scheme

## Email verification flow

1. Register with an email address and a password.
2. The account is created as unverified and a verification email is sent.
3. The frontend verification page reads the `token` query parameter from the link and sends `POST /api/auth/verify-email` with JSON `{"token":"..."}`.
4. The token is valid for 24 hours and can be used once. Successful verification enables the account.
5. Login remains unavailable until the email address is verified.
6. If the email does not arrive, call `POST /api/auth/resend-verification` with JSON `{"email":"..."}`. The endpoint always returns `202 Accepted` and does not reveal whether an account exists.

Verification tokens are generated from 256 bits of cryptographically secure randomness. Only a SHA-256 hash is stored in the database; the raw token is sent by email and is never returned by the API or written to application logs. A resend invalidates any previous outstanding token for that account.

The email link points to the configured frontend page. That page must call the verification API; this repository does not include a frontend application.

## SMTP and environment variables

Configure an SMTP provider in the deployment environment or secret manager:

- `MAIL_HOST`, `MAIL_PORT`
- `MAIL_USERNAME`, `MAIL_PASSWORD`
- `MAIL_SMTP_AUTH`, `MAIL_SMTP_STARTTLS`
- `MAIL_FROM`: verified sender address
- `EMAIL_VERIFICATION_URL`: HTTPS frontend page that consumes the token
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`: MySQL connection
- `JWT_SECRET`: Base64-encoded random key of at least 32 bytes
- `JWT_EXPIRATION_MS`: token lifetime in milliseconds (default 3600000)
- `AUTH_RATE_LIMIT_MAX_REQUESTS`: maximum authentication requests per client IP in one window (default 10)
- `AUTH_RATE_LIMIT_WINDOW_MS`: authentication rate-limit window in milliseconds (default 60000)

Generate a JWT key locally with:

```bash
openssl rand -base64 32
```

Use a different key for every environment. Never commit a real key or SMTP credential. Changing the JWT key invalidates all JWTs signed with the old key. Use HTTPS for all login and API traffic. Configure the reverse proxy and mail provider not to log or expose verification query tokens.

## Database migration

Flyway now owns schema changes and runs the versioned SQL in `student/src/main/resources/db/migration` before Hibernate validates the schema. Fresh databases receive V1–V4 automatically. Existing databases with the complete V1–V4 schema must be baselined at version 4 after verification; follow [Database Migrations](DATABASE_MIGRATIONS.md). The SQL below documents the historical V2 email-verification change only—do not run it manually against a Flyway-managed database. For MySQL 8, that historical change is:

```sql
-- Preserve access for accounts that existed before email verification was introduced.
ALTER TABLE app_users
    ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE email_verification_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    token_hash CHAR(64) NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_email_verification_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_email_verification_user
        FOREIGN KEY (user_id) REFERENCES app_users(id) ON DELETE CASCADE,
    INDEX idx_email_verification_user (user_id),
    INDEX idx_email_verification_expiry (expires_at)
);
```

New registrations explicitly set `email_verified=false`. The migration default is true only to avoid unexpectedly locking out accounts created before this feature existed. Review and adapt the migration to your data-retention and account-verification policy.

The runtime database account needs SELECT/INSERT/UPDATE on `app_users`, plus SELECT/INSERT/DELETE on `email_verification_tokens`. Use a separate migration identity for DDL. Do not grant schema administration privileges to the runtime account.

The account table used by earlier versions is:

```sql
CREATE TABLE app_users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(190) NOT NULL,
    password VARCHAR(100) NOT NULL,
    role VARCHAR(30) NOT NULL DEFAULT 'ROLE_USER',
    PRIMARY KEY (id),
    CONSTRAINT uk_app_users_email UNIQUE (email)
);
```

## Role-based access control

| Role | List/get students | Create/bulk create | Update | Delete |
|---|---:|---:|---:|---:|
| `ROLE_USER` | Yes | No | No | No |
| `ROLE_ADMIN` | Yes | Yes | Yes | Yes |

Every public registration is assigned `ROLE_USER`. The registration request does not accept a role field, and the server ignores any attempt to supply one.

### Provision the first administrator

1. Register the intended administrator through the normal registration endpoint.
2. Verify the account through its email address.
3. Have a DBA or authorized operator run the following statement using a separate privileged database session (not the application's runtime database account):

```sql
UPDATE app_users
SET role = 'ROLE_ADMIN'
WHERE email = 'verified-admin@example.com'
  AND email_verified = TRUE
  AND role = 'ROLE_USER';
```

4. Confirm exactly one intended account was updated. The user must log in again to obtain a fresh JWT after the role change.

Do not expose an admin-registration endpoint or allow a client to choose its role. Keep administrator provisioning restricted, audited, and separate from normal signup.

## Student change audit trail

The application writes append-only audit events for student CREATE, UPDATE, and DELETE operations. Each event records the authenticated actor email, action, resource type, student ID, and UTC event timestamp. Student field values and passwords are never copied into the audit record.

Create the audit table through the deployment migration before starting the application:

```sql
CREATE TABLE student_audit_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    actor_email VARCHAR(190) NOT NULL,
    event_action VARCHAR(40) NOT NULL,
    resource_type VARCHAR(40) NOT NULL,
    resource_id VARCHAR(64) NOT NULL,
    occurred_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_student_audit_resource (resource_type, resource_id),
    INDEX idx_student_audit_occurred (occurred_at)
);
```

Grant the runtime database account INSERT permission on this table. Keep UPDATE and DELETE privileges restricted to a separate database maintenance role. Export audit records to a protected, centrally managed log store for long-term retention and tamper-evident monitoring; database audit rows alone are not a tamper-proof archive.

## API usage

1. Register and complete email verification.
2. Login with the verified account credentials.
3. Copy `accessToken` from the login response.
4. Send `Authorization: Bearer <accessToken>` to protected student endpoints.

Invalid or expired JWTs receive `401 Unauthorized`. Invalid credentials and unverified accounts return the same generic login message.

## Monitoring and request tracing

Spring Boot Actuator exposes only `/actuator/health`, `/actuator/info`, and `/actuator/metrics`. Health and info are public with sensitive details hidden; all other exposed actuator endpoints, including metrics, require `ROLE_ADMIN`. Use an ADMIN bearer token when querying `/actuator/metrics`.

Every HTTP response includes `X-Request-ID`. A caller-provided value is accepted only when it contains 1–64 letters, digits, dots, underscores, or hyphens; otherwise the application generates a UUID. Request logs include this ID, HTTP method, path, status, and duration. Request bodies, query strings, authorization headers, JWTs, refresh tokens, verification/reset tokens, and passwords are deliberately excluded. Application events are emitted as structured JSON to stdout with UTC timestamps, severity, service/profile metadata, and the request ID. Forward container stdout through a trusted log collector to a centralized, access-controlled log platform to correlate events across services. Keep production application logging at INFO/WARN; never enable HTTP-header, SQL-bind, or authentication DEBUG logging.

Actuator metrics are process-local. Configure a secure metrics backend and alerting platform for production; do not expose management endpoints directly to the public internet. For multiple instances, aggregate metrics centrally.

## Production checklist

- Enforce HTTPS and secure the database connection with TLS certificate validation.
- Configure a verified SMTP sender and keep SMTP credentials in a secret manager.
- Configure the frontend verification page and a public HTTPS `EMAIL_VERIFICATION_URL`.
- Restrict Actuator metrics access to administrators and collect metrics/logs in a protected centralized platform.
- Configure alerts for repeated 401/403/429 responses, elevated 5xx rates, latency spikes, and unhealthy application/database status.
- Store JWT and database secrets in a secret manager; rotate them after exposure.
- Keep application-level authentication limits enabled and add reverse-proxy/API-gateway limits.
- The in-memory application limiter is per application instance; use a shared store or gateway enforcement when running multiple instances.
- Ensure the trusted reverse proxy configuration makes the servlet remote address represent the client; never trust arbitrary forwarded headers.
- Add password recovery, account lockout/abuse controls, and operational token cleanup before opening public registration at scale.
- Add an explicit administrator provisioning process; never accept roles from public registration payloads.
- Consider refresh-token rotation/revocation if long-lived sessions are required.
- Review data privacy, retention, audit logging, and access policies before storing real student records.


## Forgot password and reset password

- `POST /api/auth/forgot-password` accepts `{"email":"user@example.com"}` and always returns `202 Accepted`. A reset email is sent only when the address belongs to an existing, email-verified account. The response does not disclose whether an account exists.
- `POST /api/auth/reset-password` accepts `{"token":"...","newPassword":"A-New-Password-123"}`. The new password must contain 12–72 characters.
- Reset links expire after one hour and can be used only once. Requesting another reset invalidates the previous outstanding reset link for that account.
- Tokens use 256 bits of cryptographically secure randomness. Only the SHA-256 token hash is stored; the raw token is sent by email and is not returned by the API or written to application logs.
- The new password is stored using BCrypt. All outstanding reset tokens for the account are deleted after a successful reset.
- Both endpoints are covered by the authentication rate limiter. The in-memory limiter is per instance; use gateway/shared-store limits for multi-instance production.
- Configure `PASSWORD_RESET_URL` to a public HTTPS frontend page. The frontend must read the token, POST it to the reset endpoint, and remove the token from the browser URL/history immediately. Avoid third-party scripts on this page and set a strict Referrer-Policy such as `no-referrer`.

Access JWTs are stateless and remain valid until their configured expiry after a password reset. All refresh-token sessions are revoked when a password reset succeeds. Keep access JWT lifetimes short.

### Password reset database migration

Flyway applies the password-reset schema as V3 on a fresh database. Existing databases must be baselined only after confirming that this table and its constraints already exist. The runtime database account requires SELECT, INSERT, and DELETE on `password_reset_tokens`, plus UPDATE on `app_users`; Flyway uses the separate migration identity for DDL.

## Refresh tokens and session rotation

- Login now returns an access JWT plus an opaque refresh token. The access token is short-lived (one hour by default); the refresh token has a 30-day absolute session lifetime by default.
- `POST /api/auth/refresh` accepts `{"refreshToken":"..."}` and returns a new access/refresh pair. Each refresh token is single-use. Rotation preserves the original session expiry rather than extending it indefinitely.
- `POST /api/auth/logout` accepts the refresh token and revokes every active token in that token family. It returns `204 No Content`; repeated or unknown logout requests do not disclose token status.
- Refresh tokens contain 256 bits of cryptographically secure randomness. Only SHA-256 hashes are stored in MySQL; raw refresh tokens are returned only at login/refresh and are never logged.
- Reuse of a previously rotated token is treated as potential token theft: all active refresh tokens in that family are revoked. Clients must authenticate again.
- Refresh requests lock the presented token row while rotating it to prevent two concurrent requests from successfully consuming the same token.
- Password reset revokes all active refresh-token sessions for the account. Existing stateless access JWTs remain usable only until their normal expiry.
- Rate limiting covers login, registration, email verification, password recovery, refresh, and logout. The in-memory limiter is per instance; multi-instance production deployments also need gateway/shared-store enforcement.

### Refresh token API examples

Login response (sensitive values abbreviated):

```json
{
  "accessToken": "<short-lived-jwt>",
  "tokenType": "Bearer",
  "expiresIn": 3600,
  "refreshToken": "<opaque-one-time-refresh-token>",
  "refreshExpiresIn": 2592000
}
```

Refresh request:

```json
{"refreshToken":"<current-refresh-token>"}
```

Logout request:

```json
{"refreshToken":"<current-refresh-token>"}
```

Store refresh tokens in a secure, platform-protected store. For browser clients, prefer a Secure, HttpOnly, SameSite cookie managed by a backend-for-frontend; do not place refresh tokens in localStorage or expose them to third-party JavaScript. Always use HTTPS and avoid logging request bodies.

### Refresh token database migration

Flyway applies the refresh-token schema as V4 on a fresh database. Existing databases must be baselined only after confirming that the table, constraints, and indexes already exist. The runtime database account requires SELECT, INSERT, and UPDATE on `refresh_tokens`; Flyway uses the separate migration identity for DDL. Retain revoked token hashes until the associated session family expires so reuse detection remains possible; schedule cleanup of expired families after the security-retention window.
