# Student REST API

Base URL: `http://localhost:8081`

Interactive OpenAPI documentation is available when the application is running:

- Swagger UI: `http://localhost:8081/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8081/v3/api-docs`

## Authentication

Authentication is not currently implemented. Do not expose this API to the public
internet or use it with real student data until an authentication and authorization
layer is added.

## Student representation

The current JSON property for the hall-ticket number is `halTickatno`, matching the
existing JavaBean accessor. A future API version should correct this spelling with a
backward-compatible migration.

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

Validation rules:
- `name`, `qualification`, and `course` must not be blank and may contain at most 100 characters.
- `rollno`, `year`, and `halTickatno` must be positive integers.

## Endpoints

| Method | Path | Purpose | Success |
|---|---|---|---|
| POST | `/api/students` | Create one student | 200 |
| POST | `/api/students/bulk` | Create multiple students | 200 |
| GET | `/api/students` | List all students | 200 |
| GET | `/api/students/{id}` | Get one student | 200 |
| PUT | `/api/students/{id}` | Update a student | 200 |
| DELETE | `/api/students/{id}` | Delete a student | 200 |

A missing student returns `404`. Invalid request bodies return `400` with a
`validationErrors` object. Unexpected server errors return a generic `500` response
without exposing internal exception details.

## Example requests

Create:
```bash
curl -X POST http://localhost:8081/api/students \
  -H "Content-Type: application/json" \
  -d '{"name":"Surya","rollno":101,"qualification":"BSc","course":"Computer Science","year":3,"halTickatno":1001}'
```

List:
```bash
curl http://localhost:8081/api/students
```

Get by ID:
```bash
curl http://localhost:8081/api/students/1
```

Update:
```bash
curl -X PUT http://localhost:8081/api/students/1 \
  -H "Content-Type: application/json" \
  -d '{"name":"Surya Updated","rollno":102,"qualification":"MSc","course":"IT","year":2,"halTickatno":1002}'
```

Delete:
```bash
curl -X DELETE http://localhost:8081/api/students/1
```

## CORS

The controller currently allows browser requests from `http://localhost:3000` and
`http://localhost:5173`. Update this allowlist for the actual frontend deployment;
avoid wildcard origins when credentials are used.
