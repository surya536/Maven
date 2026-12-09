# Student Management API

Base URL: `http://localhost:8081`

All endpoints except registration, login, email verification, password recovery,
health, and info require a valid Bearer access token.

## AI assistant (initial phase)

The AI routes are additive and do not change the existing authentication or student
API contracts. The initial chatbot answers Maven portal usage questions only; it
does not yet query student records.

### Chatbot

`POST /api/ai/chat`

Requires an authenticated USER or ADMIN access token.

Request:

```json
{
  "message": "How do I add a student?"
}
```

Response:

```json
{
  "answer": " ... ",
  "provider": "OpenAI"
}
```

The message is required and limited to 2,000 characters. If the OpenAI key is not
configured, the endpoint returns `503`. Provider failures return a generic gateway
error; API keys and provider response bodies are not returned to the client.

Configure `OPENAI_API_KEY`, `OPENAI_MODEL`, and optionally
`OPENAI_TIMEOUT_SECONDS` in the backend environment. The API key must never be
placed in the React/Vite environment or committed to source control. The backend
uses OpenAI's Responses API with `store: false`.

Smart Search and AI Analytics will be introduced as separate additive endpoints in
the next implementation phase. Their query execution and all database access will
remain inside Spring Boot.

## Authentication

### Register

`POST /api/auth/register`

Request:

```json
{
  "email": "student@example.com",
  "password": "a-long-password"
}
```

Registration creates an unverified USER account. Public registration cannot create
an ADMIN account. Passwords must be 12–72 characters. The API returns `201` with
no response body.

### Login

`POST /api/auth/login`

Request:

```json
{
  "email": "student@example.com",
  "password": "a-long-password"
}
```

Response includes `accessToken`, `tokenType`, `expiresIn`, `refreshToken`, and
`refreshExpiresIn`.

### Verify email

`POST /api/auth/verify-email`

Request: `{"token":"..."}`

### Resend verification

`POST /api/auth/resend-verification`

Request: `{"email":"student@example.com"}`

### Forgot password

`POST /api/auth/forgot-password`

Request: `{"email":"student@example.com"}`

### Reset password

`POST /api/auth/reset-password`

Request: `{"token":"...","newPassword":"a-new-long-password"}`

### Refresh access token

`POST /api/auth/refresh`

Request: `{"refreshToken":"..."}`

Refresh tokens are rotated. The previous refresh token becomes invalid after a
successful refresh.

### Logout

`POST /api/auth/logout`

Request: `{"refreshToken":"..."}`

## Students

All student endpoints require a Bearer access token.

- `GET /api/students`: USER or ADMIN
- `GET /api/students/{id}`: USER or ADMIN
- `POST /api/students`: ADMIN only
- `POST /api/students/bulk`: ADMIN only
- `PUT /api/students/{id}`: ADMIN only
- `DELETE /api/students/{id}`: ADMIN only

Student fields: `name`, `rollno`, `qualification`, `course`, `year`, and
`halTickatno`. Required strings must be nonblank and at most 100 characters;
numeric fields must be positive.

## Errors

- `401`: missing or invalid access token.
- `403`: authenticated user lacks the required role.
- `404`: requested student does not exist.
- `409`: email is already registered.
- `429`: authentication endpoint rate limit exceeded; retry after the number of seconds in the `Retry-After` header.
- `500`: generic server error without internal diagnostics.

## Authentication rate limiting

`POST /api/auth/login` and `POST /api/auth/register` are limited per client IP address
using a fixed window. The default allows 10 requests per 60 seconds; excess requests
receive `429 Too Many Requests` and a `Retry-After` header. Configure
`AUTH_RATE_LIMIT_MAX_REQUESTS` and `AUTH_RATE_LIMIT_WINDOW_MS` for your deployment.
Other API routes are not limited by this application filter. Add gateway-level limits
for broader abuse protection. The application uses the servlet remote address and
does not trust client-supplied `X-Forwarded-For` headers.

## Operational monitoring

- Health: `GET /actuator/health` (public; response details are hidden)
- Application info: `GET /actuator/info` (public)
- Metrics index and individual metrics: `GET /actuator/metrics` and
  `GET /actuator/metrics/{name}` (requires `ROLE_ADMIN`)

Only `health`, `info`, and `metrics` are exposed over HTTP. Supply a valid ADMIN JWT
for metrics requests. Each HTTP response includes an `X-Request-ID` header. Clients
may supply a safe ID using the same header; invalid values are replaced with a
generated UUID. Server logs include the request ID, method, path, status, and duration.
Request bodies, query strings, authorization headers, and credentials are not logged.

## Audit trail

Student create, update, and delete operations produce an audit event containing the
authenticated actor email, action, student ID, and UTC timestamp. Student data and
passwords are excluded from audit records. The audit table is internal and is not
exposed through a public API endpoint.

## CORS and browser clients

The controller currently allows browser requests from `http://localhost:3000` and
`http://localhost:5173`. Update this allowlist for the actual frontend deployment.
Use HTTPS in production. For browser applications, consider a backend-for-frontend
with Secure, HttpOnly, SameSite cookies rather than exposing bearer tokens to JavaScript.
