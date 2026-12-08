# Database Migrations with Flyway

The application uses Flyway to apply ordered, versioned MySQL schema changes before
Hibernate validates the schema. Migration files are stored in
`student/src/main/resources/db/migration` and are packaged with the application.

## Migration sequence

| Version | File | Purpose |
|---|---|---|
| V1 | `V1__create_core_schema.sql` | Creates `student`, `app_users`, and `student_audit_events` |
| V2 | `V2__email_verification.sql` | Adds `email_verified` and verification-token storage |
| V3 | `V3__password_reset_tokens.sql` | Creates password-reset token storage |
| V4 | `V4__refresh_tokens.sql` | Creates rotating refresh-token storage |

For a brand-new, empty database, Flyway applies V1 through V4 automatically at
application startup. Do not run the legacy SQL files in `docs/migrations/*-mysql8.sql`
on a database already managed by Flyway; they are retained as historical/manual
migration references.

## New database setup

1. Create an empty MySQL 8 database (for example, `college`).
2. Configure `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` for the runtime account.
3. Configure `FLYWAY_DB_URL`, `FLYWAY_DB_USERNAME`, and `FLYWAY_DB_PASSWORD`
   for a separate migration account. The Flyway URL must point to the same database.
4. Start the application. Flyway creates the schema and records applied versions in
   `flyway_schema_history`; Hibernate then validates the resulting schema.

The runtime account should have only the DML privileges required by the application.
The migration account needs the DDL and schema-history privileges for reviewed
migrations (CREATE, ALTER, INDEX, REFERENCES, SELECT, INSERT, UPDATE, DELETE).
Do not use the migration account for normal application queries.

## Existing database adoption

The current application schema may already have been created by the earlier manual SQL
scripts. Do **not** start Flyway against such a non-empty schema without baselining it:
Flyway correctly refuses to guess whether the existing objects match the migration
history.

For a database that has already completed the full schema represented by V1–V4:

1. Stop the application and take a verified backup.
2. Confirm that all expected objects exist: `student`, `app_users` (including
   `email_verified`), `student_audit_events`, `email_verification_tokens`,
   `password_reset_tokens`, and `refresh_tokens`. Check columns, indexes, foreign
   keys, and data types against V1–V4.
3. Install a Flyway 8-compatible CLI with the MySQL driver available. Use a protected
   Flyway configuration file or secret environment variables; do not put passwords in
   shell history.
4. Run the Flyway baseline command against the same database, setting the baseline
   version to 4. For example, with connection values supplied securely through the
   CLI configuration:
   
   ```bash
   flyway -url="jdbc:mysql://DB_HOST:3306/college?sslMode=VERIFY_IDENTITY" \
     -user="MIGRATION_USER" -baselineVersion=4 \
     -baselineDescription="Existing schema verified through V4" baseline
   ```

5. Run `flyway info` and verify the baseline row is version 4. The application can
   then start; future migrations must use versions greater than 4.
6. Verify the application starts successfully and Hibernate reports no schema
   validation errors.

**Important:** Baseline version 4 is only correct when the database already contains
the complete V1–V4 schema. If any table, column, index, or constraint is missing, stop
and reconcile the schema with a DBA first. Do not baseline an incomplete or unknown
database just to bypass Flyway validation. Test this procedure on a restored backup
before production.

## Adding a future migration

- Add a new immutable SQL file using the next version, for example
  `V5__add_student_status.sql`.
- Never edit a migration that has already been applied in a shared environment.
- Keep migrations forward-only and compatible with the application rollout/rollback
  strategy.
- Review SQL and test it against both a fresh database and a copy of the current
  production schema.
- Do not enable Flyway clean in any environment.

## Runtime configuration

- `spring.flyway.enabled=true`
- `spring.flyway.locations=classpath:db/migration`
- `spring.flyway.validate-on-migrate=true`
- `spring.flyway.clean-disabled=true`
- Production requires the three `FLYWAY_DB_*` variables and uses them separately
  from the runtime `DB_*` credentials.
- Hibernate remains `ddl-auto=validate`; it never creates or changes production tables.
- The H2 test profile disables automatic Flyway startup for the existing test suite.
  A dedicated integration test runs all four migrations against an isolated H2
  database in MySQL compatibility mode.
