# Stage 20 — Production Release and Deployment Automation

This stage adds an immutable container release pipeline and an explicitly approved
production deployment workflow. It does not deploy automatically when a pull request
is merged and it does not assume a particular cloud provider.

## 1. Release a version

Only semantic-version Git tags matching `vMAJOR.MINOR.PATCH` start the release
workflow. Create the tag from the reviewed commit that is intended for release:

```bash
git checkout <reviewed-release-commit>
git tag -a v1.0.0 -m "Student API v1.0.0"
git push origin v1.0.0
```

The `Student API Release` workflow then:

1. Checks out the exact tag and runs `mvn clean verify`.
2. Generates the CycloneDX dependency SBOM.
3. Builds the production Docker image from `student/Dockerfile`.
4. Publishes version and commit-SHA tags to GitHub Container Registry (GHCR).
5. Produces BuildKit SBOM and provenance metadata.
6. Signs the immutable image digest with keyless Cosign using GitHub Actions OIDC.
7. Publishes GitHub build-provenance and CycloneDX SBOM attestations.
8. Creates a GitHub Release with generated release notes.

Image naming:

```text
ghcr.io/surya536/maven/student-api:v1.0.0
ghcr.io/surya536/maven/student-api:sha-<commit>
```

The digest emitted by the build is the immutable deployment identity. Tags are
human-readable aliases and must not be treated as immutable.

## 2. Prepare the production host once

Use a Linux host with Docker Engine, Docker Compose v2, OpenSSH, and curl. The
deployment host must already have:

- A checked-out copy of this repository containing `student/compose.yaml`; set `DEPLOY_PATH` to the repository root (the workflow changes into its `student/` directory).
- A production `student/.env` file populated from `student/.env.example`.
- Network access to the production MySQL database and the required SMTP service.
- A trusted HTTPS reverse proxy in front of the API; the Compose API port binds
  to loopback only.
- A persistent Docker volume for Redis data and a tested database backup process.

The deployment host pulls private GHCR images using a dedicated, read-only
`read:packages` credential. Authenticate once as the deployment operator and
store credentials with the host's Docker credential helper (not in this repo):

```bash
docker login ghcr.io
```

Use a dedicated GitHub token with only package-read access. Never paste it into
workflow YAML, commit it, or pass it as a command-line argument. Ensure the
host's Docker credential store is protected and rotate the token periodically.

The `student/.env` file must contain the production variables described in
[Deployment](DEPLOYMENT.md), including separate runtime and Flyway database
credentials, JWT secret, Redis password, SMTP credentials, and exact CORS origins.
The deployment workflow does not create or upload this file.

## 3. Configure GitHub Environment protection

Create a GitHub Environment named `production` in repository Settings → Environments.
Configure required reviewers and any deployment branch/tag restrictions required
by your release policy. The workflow references this environment, so its approval
rules are evaluated before the deployment job can access environment secrets.

Add these secrets to the `production` environment:

| Secret | Required | Description |
|---|---|---|
| `DEPLOY_HOST` | Yes | DNS name or IP address of the production SSH host |
| `DEPLOY_USER` | Yes | Restricted SSH deployment account |
| `DEPLOY_SSH_PRIVATE_KEY` | Yes | Private key for that account |
| `DEPLOY_KNOWN_HOSTS` | Yes | Pre-verified SSH host-key line(s), obtained out-of-band |
| `DEPLOY_PATH` | Yes | Absolute path to the checked-out repo directory on the host |
| `DEPLOY_SSH_PORT` | No | SSH port; defaults to 22 |
| `PRODUCTION_HOST_PORT` | No | Loopback-published API port; defaults to 8081 |

Use a dedicated deployment account with only the permissions needed to run the
approved Compose project. Restrict inbound SSH to trusted GitHub runner egress
ranges or, preferably, use a self-hosted runner inside the private network. Do not
disable SSH host-key checking; `DEPLOY_KNOWN_HOSTS` must contain the verified key.

## 4. Deploy an approved release

After a release has completed successfully, open Actions → Student API Production
Deployment → Run workflow. Enter the semantic version tag (for example `v1.0.0`).
The production environment approval gate must be satisfied before the deployment
job proceeds.

Before connecting to the host, the workflow verifies the image's Cosign keyless
signature. It only accepts signatures issued by this repository's
`student-release.yml` workflow for a semantic-version tag and by the GitHub
Actions OIDC issuer.

The remote deployment script then:

1. Pulls the selected GHCR image.
2. Captures the currently running image for rollback.
3. Updates only the `student-api` Compose service, keeping Redis and its volume.
4. Waits up to 150 seconds for `/actuator/health/readiness` on the loopback port.
5. Restores the previous image if the new container does not become healthy.

The remote Compose project must be the production checkout under `DEPLOY_PATH/student`; `DEPLOY_PATH` itself is the repository root. The workflow exports the configured host port so the Compose port mapping and readiness check use the same value.
The workflow uses `STUDENT_API_IMAGE` to override the Compose image and runs
`docker compose up --no-build`; it will not build an image on the production host.

## 5. Rollback

The workflow attempts an automatic rollback when the readiness probe fails. For
a deliberate rollback, rerun the production deployment workflow with the previous
known-good semantic version tag. Keep previous GHCR image versions available and
retain the database backup needed for the release.

Database schema changes must remain backward-compatible with the previous
application version. Do not automatically reverse Flyway migrations as part of
an application rollback. Review the migration state and restore from a tested
backup only under the database recovery procedure.

## 6. Operational safeguards

- Release publishing is tag-triggered; production deployment is manual and
  environment-protected.
- Never deploy a mutable `latest` tag. Use a semantic-version release tag.
- The release workflow signs the image digest and publishes SBOM/provenance
  attestations; deployment verifies the signature before SSH access.
- GitHub-hosted runner deployment requires a reachable SSH endpoint. Prefer a
  self-hosted runner for hosts on private networks.
- Monitor readiness, Prometheus alerts, structured logs, and reverse-proxy
  health after each deployment.
- Keep database backups, Redis persistence, host patching, TLS renewal, and
  incident response under separate operational controls.
- No production server, secret, DNS record, or cloud resource is created by this
  repository workflow. Those must be provisioned and reviewed by the operator.
