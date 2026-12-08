# Authentication and JWT Setup

## What is implemented

- Public registration: `POST /api/auth/register`
- Public login: `POST /api/auth/login`
- BCrypt password hashing
- Stateless JWT bearer authentication for all other endpoints
- Role-based authorization: `ROLE_USER` can read student records; `ROLE_ADMIN` can create, update, and delete
- One-hour token lifetime by default
- Per-client rate limiting for login and registration (10 requests per 60 seconds by default)
- Every self-registered account receives `ROLE_USER`; registration cannot assign elevated roles
- Swagger UI advertises the HTTP Bearer JWT scheme

## Environment variables

Configure these values in the deployment environment or secret manager:

- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`: MySQL connection
- `JWT_SECRET`: Base64-encoded random key of at least 32 bytes
- `JWT_EXPIRATION_MS`: token lifetime in milliseconds (default 3600000)
- `AUTH_RATE_LIMIT_MAX_REQUESTS`: maximum login or registration requests per client IP in one window (default 10)
- `AUTH_RATE_LIMIT_WINDOW_MS`: authentication rate-limit window in milliseconds (default 60000)

Generate a key locally with:

```bash
openssl rand -base64 32
```

Use a different key for every environment. Never commit a real key. Changing the key
invalidates all JWTs signed with the old key. Use HTTPS for all login and API traffic.

## Database migration

Because Hibernate is configured with `ddl-auto=validate`, create the account table
through a reviewed database migration before starting the application against an
existing database. For MySQL 8:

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

The runtime database account needs only the privileges required by the application
(for this table: SELECT and INSERT; include UPDATE/DELETE only if later features need
them). Do not grant schema administration privileges to the runtime account. Use a
separate migration account for DDL.

## Role-based access control

| Role | List/get students | Create/bulk create | Update | Delete |
|---|---:|---:|---:|---:|
| `ROLE_USER` | Yes | No | No | No |
| `ROLE_ADMIN` | Yes | Yes | Yes | Yes |

Every public registration is assigned `ROLE_USER`. The registration request does not
accept a role field, and the server ignores any attempt to supply one.

### Provision the first administrator

1. Register the intended administrator through the normal registration endpoint.
2. Verify the account identity through your organization's approved process.
3. Have a DBA or authorized operator run the following statement using a separate
   privileged database session (not the application's runtime database account):

```sql
UPDATE app_users
SET role = 'ROLE_ADMIN'
WHERE email = 'verified-admin@example.com'
  AND role = 'ROLE_USER';
```

4. Confirm exactly one intended account was updated. The user must log in again to
   obtain a fresh JWT after the role change.

Do not expose an admin-registration endpoint or allow a client to choose its role.
Keep administrator provisioning restricted, audited, and separate from normal signup.
The application reloads current user authorities from the database when validating
each bearer token, so role changes take effect for subsequent requests after login
with a newly issued token.

## Student change audit trail

The application writes append-only audit events for student CREATE, UPDATE, and DELETE
operations. Each event records the authenticated actor email, action, resource type,
student ID, and UTC event timestamp. Student field values and passwords are never
copied into the audit record.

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

Grant the runtime database account INSERT permission on this table. Keep UPDATE and
DELETE privileges restricted to a separate database maintenance role. Export audit
records to a protected, centrally managed log store for long-term retention and
tamper-evident monitoring; database audit rows alone are not a tamper-proof archive.

## API usage

1. Register with an email and a password of 12–72 characters.
2. Login with the same credentials.
3. Copy `accessToken` from the login response.
4. Send `Authorization: Bearer <accessToken>` to protected student endpoints.

Invalid or expired tokens receive `401 Unauthorized`. Invalid credentials return a
generic message and do not reveal whether an email exists.

## Monitoring and request tracing

Spring Boot Actuator exposes only `/actuator/health`, `/actuator/info`, and
`/actuator/metrics`. Health and info are public with sensitive details hidden;
all other exposed actuator endpoints, including metrics, require `ROLE_ADMIN`.
Use an ADMIN bearer token when querying `/actuator/metrics`.

Every HTTP response includes `X-Request-ID`. A caller-provided value is accepted only
when it contains 1–64 letters, digits, dots, underscores, or hyphens; otherwise the
application generates a UUID. Request logs include this ID, HTTP method, path,
status, and duration. Request bodies, query strings, authorization headers, JWTs,
and passwords are deliberately excluded. Forward the ID to a centralized log
platform to correlate events across services.

Actuator metrics are process-local. Configure a secure metrics backend and alerting
platform for production; do not expose management endpoints directly to the public
internet. For multiple instances, aggregate metrics centrally.

## Production checklist

- Enforce HTTPS and secure the database connection with TLS certificate validation.
- Restrict Actuator metrics access to administrators and collect metrics/logs in a protected centralized platform.
- Configure alerts for repeated 401/403/429 responses, elevated 5xx rates, latency spikes, and unhealthy application/database status.
- Store JWT and database secrets in a secret manager; rotate them after exposure.
- Keep application-level login/registration limits enabled and add reverse-proxy/API-gateway limits.
- The in-memory application limiter is per application instance; use a shared store or gateway enforcement when running multiple instances.
- Ensure the trusted reverse proxy configuration makes the servlet remote address represent the client; never trust arbitrary forwarded headers.
- Add email verification, account recovery, and account lockout/abuse controls before
  opening public registration.
- Add an explicit administrator provisioning process; never accept roles from public
  registration payloads.
- Consider refresh-token rotation/revocation if long-lived sessions are required.
- Review data privacy, retention, audit logging, and access policies before storing
  real student records.
