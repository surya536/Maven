# Student REST API

Base URL: `http://localhost:8081`

## Interactive API documentation

- Swagger UI: `http://localhost:8081/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8081/v3/api-docs`

Use Swagger's **Authorize** control to provide a JWT as a Bearer token.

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
|---|---|---|---|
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
- `500`: generic server error without internal diagnostics.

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
