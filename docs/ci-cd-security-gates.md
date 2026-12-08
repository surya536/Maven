# CI/CD security gates

The Student Maven pipeline runs security checks on pull requests and pushes that
touch the Student application, its CI workflow, or Dependabot configuration.

## Required security checks

- **Dependency review:** Pull requests fail when newly introduced dependencies
  have a High or Critical advisory.
- **Secret detection:** Gitleaks scans repository history for committed secrets.
  Never add credentials to source files, test fixtures, workflow output, or
  pull-request descriptions. Rotate any credential that is accidentally exposed.
- **Source/configuration scan:** Trivy reports dependency vulnerabilities and
  infrastructure/configuration findings. This is visibility for the current
  dependency baseline; it does not block on pre-existing findings.
- **Dependency-change gate:** Dependency Review blocks newly introduced High
  and Critical advisories in pull requests.
- **Container scan:** Trivy blocks fixable High/Critical operating-system
  package vulnerabilities in the production Docker image built by CI.
- **SBOMs:** CycloneDX creates a Maven dependency SBOM, and Trivy creates a
  container-image SBOM. Both are uploaded as the
  `student-sbom-<commit-sha>` workflow artifact for 90 days.

## Gate policy

The dependency-change gate blocks newly introduced High and Critical dependency
advisories. The source Trivy scan reports existing dependency and configuration
findings for review without failing the build, because the current Spring Boot
2.7 application contains legacy framework findings that require a separately
planned framework migration. The container gate blocks fixable High and Critical
OS-package vulnerabilities; unfixed findings are excluded from the blocking
scan but must still be reviewed during security maintenance.

A failed gate must be investigated before merging. Prefer upgrading the affected
dependency or base image. If a finding is a confirmed false positive or cannot
yet be remediated, document the affected component, advisory, rationale,
mitigation, owner, and review/expiry date in the pull request. Do not silently
disable a scanner or lower the severity threshold to make a build pass.

## Operational notes

- Dependabot checks Maven dependencies, GitHub Actions, and the Docker base
  image weekly.
- Keep GitHub Actions and scanner versions current; review major-version changes
  before adopting them.
- SBOM artifacts are build outputs, not proof that an image is vulnerability-free.
  Regenerate and review them for each release.
- The current CI scans the source dependency manifest and the exact image built
  in that workflow. Release pipelines should scan the final published image
  digest again before deployment.
- Configure repository branch protection separately to require the
  `Dependency review` and `Security scans and build` checks before merging.
