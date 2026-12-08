# Student API Monitoring and Alert Runbook

## Metrics exposed

The application exposes `/actuator/prometheus`. The endpoint is protected by the existing
Spring Security rule for `/actuator/**` and requires an ADMIN bearer token.

Application metrics added in this stage:

| Metric | Type | Labels | Purpose |
|---|---|---|---|
| `app_http_requests_total` | Counter | method, status, outcome | Request volume and status distribution |
| `app_http_request_duration_seconds` | Histogram | method, outcome | Request latency and p95/p99 analysis |
| `app_auth_rate_limit_rejections_total` | Counter | endpoint | Authentication rate-limit rejections |

Metrics intentionally do not use request paths, client IPs, usernames, email addresses,
request IDs, or token values as labels. This keeps cardinality bounded and avoids
putting personal or secret data into the metrics backend. Existing Spring Boot and
JVM metrics are also available through Micrometer.

## Prometheus setup

1. Deploy Prometheus in a private monitoring network.
2. Adapt `prometheus.yml` to the real HTTPS hostname and scrape interval.
3. Create a dedicated, verified ADMIN service account with access to the protected
   Actuator endpoint.
4. Provide a short-lived JWT in the configured credentials file through a secret
   manager or sidecar. Rotate it before expiry and atomically replace the file.
   Never store bearer tokens in Git or plain scrape configuration.
5. Load `alert-rules.yml` and validate both files with the Prometheus tooling before
   production rollout.
6. Route alerts to the organization's on-call destination through Alertmanager.

A static JWT will expire. Do not deploy the sample scrape configuration until an
automated token-rotation mechanism is in place. For environments that cannot safely
rotate a scraper JWT, put a private authenticated metrics proxy in front of the
endpoint and use the organization's approved machine-to-machine authentication.

## Alert response

### StudentApiScrapeUnavailable — critical

- Check application/container health and recent deployment events.
- Verify DNS, TLS certificate validity, network policy, and Prometheus target status.
- Confirm the service-account JWT is current and has ADMIN authority.
- Check application startup logs for database migration or configuration failures.
- Restore scrape access; do not make the metrics endpoint public as a workaround.

### StudentApiHighServerErrorRate — critical

- Check request logs for `status >= 500` and correlate using `requestId`.
- Inspect recent releases, database health, connection pool saturation, and downstream
  SMTP or dependency failures.
- Roll back the application only after checking database migration compatibility.
- Record the affected time window and representative correlation IDs.

### StudentApiHighRequestLatency — warning

- Compare p95 latency with request volume, JVM/GC metrics, database connection pool
  metrics, and database query latency.
- Check recent releases and downstream dependency health.
- Use sampled traces or targeted diagnostics; avoid enabling broad DEBUG/SQL-bind
  logging in production.

### StudentApiRateLimitStoreUnavailable — critical

- Check Redis container/service health, memory pressure, restart history, and network reachability.
- Verify `REDIS_HOST`, `REDIS_PORT`, and secret-manager delivery of `REDIS_PASSWORD`.
- Confirm the API and Redis are on the intended private network and that Redis is not publicly exposed.
- Restore Redis availability; authentication endpoints intentionally return HTTP 503 rather than bypassing rate limits.
- After recovery, verify login, registration, and token endpoints and monitor the storage-error counter.

### StudentApiAuthenticationRateLimitSpike — warning

- Review counts by the fixed endpoint label and correlate with gateway/WAF logs.
- Check whether there is a legitimate client retry loop or a sudden integration
  rollout before treating it as an attack.
- Apply gateway controls or investigate suspicious traffic using approved security
  procedures. Do not add IP addresses or account identifiers as metric labels.

## Threshold tuning and limitations

The included thresholds are starter values, not universal SLOs. Tune them using
normal traffic baselines and an agreed service-level objective. The application rate
limiter remains in-memory and per instance; production multi-instance deployments
should also enforce shared limits at the API gateway or a shared store.

Prometheus metrics and application logs are complementary. Metrics identify trends
and trigger alerts; JSON logs provide the request-level context. Keep both systems
private, access-controlled, encrypted, and subject to documented retention.
