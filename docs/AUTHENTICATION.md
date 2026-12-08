# Authentication and JWT Setup

## What is implemented

- Public registration: `POST /api/auth/register`
- Public login: `POST /api/auth/login`
- BCrypt password hashing
- Stateless JWT bearer authentication for all other endpoints
- One-hour token lifetime by default
- Every self-registered account receives `ROLE_USER`; registration cannot assign elevated roles
- Swagger UI advertises the HTTP Bearer JWT scheme

## Environment variables

Configure these values in the deployment environment or secret manager:

- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`: MySQL connection
- `JWT_SECRET`: Base64-encoded random key of at least 32 bytes
- `JWT_EXPIRATION_MS`: token lifetime in milliseconds (default 3600000)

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

## API usage

1. Register with an email and a password of 12–72 characters.
2. Login with the same credentials.
3. Copy `accessToken` from the login response.
4. Send `Authorization: Bearer <accessToken>` to protected student endpoints.

Invalid or expired tokens receive `401 Unauthorized`. Invalid credentials return a
generic message and do not reveal whether an email exists.

## Production checklist

- Enforce HTTPS and secure the database connection with TLS certificate validation.
- Store JWT and database secrets in a secret manager; rotate them after exposure.
- Add rate limiting at the reverse proxy/API gateway for registration and login.
- Add email verification, account recovery, and account lockout/abuse controls before
  opening public registration.
- Add an explicit administrator provisioning process; never accept roles from public
  registration payloads.
- Consider refresh-token rotation/revocation if long-lived sessions are required.
- Review data privacy, retention, audit logging, and access policies before storing
  real student records.
