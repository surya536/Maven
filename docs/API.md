# Student REST API

Base URL: `http://localhost:8081`

## Interactive API documentation

- Swagger UI: `http://localhost:8081/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8081/v3/api-docs`

Use Swagger's **Authorize** control to provide a JWT as a Bearer token.

## AI assistant (initial phase)

AI routes are additive and do not change existing authentication or student API
contracts. The first chatbot phase answers Maven portal usage questions only; it
does not query student records.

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

AI POST endpoints are rate-limited per authenticated user using Redis. Defaults
allow 20 requests per 60 seconds. Configure `AI_RATE_LIMIT_MAX_REQUESTS` and
`AI_RATE_LIMIT_WINDOW_MS`. The filter fails closed if Redis is unavailable.

Smart Search and AI Analytics will be added as separate endpoints in subsequent
phases. Their query execution and all database access will remain inside Spring Boot.

## Authentication

Student endpoints require a valid JWT. Registration and login are public.

### Register

`POST /api/auth/register`

```json
{
  "email": "student@example.com",
  "password": "Use-a-long-unique-password"
}
```

Passwords must contain 12–72 characters. They are stored as BCrypt hashes.
New registrations receive the standard `ROLE_USER` role; public registration cannot
create administrators.

Successful registration returns `201 Created`. Duplicate email returns `409 Conflict`.

### Login

`POST /api/auth/login`

```json
{
  "email": "student@example.com",
  "password": "Use-a-long-unique-password"
}
```

Response:

```json
{
  "accessToken": "<JWT>",
  "tokenType": "Bearer",
  "expiresIn": 3600
}
```

### Use the token

Send the token in the Authorization header for every student API request:

```http
Authorization: Bearer <JWT>
```

Example:

```bash
curl http://localhost:8081/api/students \
  -H "Authorization: Bearer <JWT>"
```

Tokens expire after one hour by default. Configure `JWT_EXPIRATION_MS` to change
the lifetime. Keep the JWT signing key private and rotate it if exposed. Existing
tokens become invalid when the signing key changes.

## Student representation

```json
{
  "name": "Surya",
  "rollno": 101,
  "qualification": "BSc",
  "course": "Computer Science",
  "year": 3,
  "halTickatno": 1001
}
```

The current JSON property `halTickatno` follows the existing JavaBean accessor. A
future API version should correct the spelling through a backward-compatible migration.

Validation:
- `name`, `qualification`, and `course` must not be blank and may contain at most 100 characters.
- `rollno`, `year`, and `halTickatno` must be positive.

## Student endpoints

All endpoints below require a valid JWT and the role shown in the access matrix.

| Method | Path | Purpose | Required role | Success |
|---|---|---|---|---|
| POST | `/api/students` | Create one student | ADMIN | 200 |
| POST | `/api/students/bulk` | Create multiple students | ADMIN | 200 |
| GET | `/api/students` | List all students | USER or ADMIN | 200 |
| GET | `/api/students/{id}` | Get one student | USER or ADMIN | 200 |
| PUT | `/api/students/{id}` | Update a student | ADMIN | 200 |
| DELETE | `/api/students/{id}` | Delete a student | ADMIN | 200 |

Common errors:
- `400`: invalid request body; field details are returned in `validationErrors`.
- `401`: missing, invalid, or expired JWT.
- `403`: authenticated user lacks the role required by the endpoint.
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
