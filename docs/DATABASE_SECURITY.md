# Database Security

## Application configuration

The application reads its database connection from `DB_URL`, `DB_USERNAME`, and
`DB_PASSWORD`. There are intentionally no fallback credentials. Configure these
variables in your local shell, deployment platform, or CI secret store. Do not commit
a real `.env` file.

The application uses Flyway for reviewed, versioned schema migrations and Hibernate
`ddl-auto=validate` to check the migrated schema. Flyway uses the separate
`FLYWAY_DB_URL`, `FLYWAY_DB_USERNAME`, and `FLYWAY_DB_PASSWORD` connection in production;
the application runtime connection remains restricted to DML. See
[Database Migrations](DATABASE_MIGRATIONS.md) for fresh-database setup and the safe
one-time baseline procedure for existing V1–V4 schemas. SQL logging and Open Session
in View are disabled.

## Create a least-privilege MySQL account

Run the following as a database administrator. Replace the example password with a
unique, randomly generated secret and store it in your deployment secret manager.

```sql
CREATE USER 'student_app'@'localhost'
  IDENTIFIED BY 'REPLACE_WITH_A_LONG_RANDOM_SECRET';

GRANT SELECT, INSERT, UPDATE, DELETE
  ON college.*
  TO 'student_app'@'localhost';

SHOW GRANTS FOR 'student_app'@'localhost';
```

The runtime account should not have `CREATE`, `ALTER`, `DROP`, `GRANT OPTION`,
or administrative privileges. Use a separate, temporary migration account for Flyway schema changes. If the application connects from another host or container,
replace `localhost` with the narrowest permitted host/network rather than using `%`.

## Production requirements

- Require TLS for database connections and validate the database server certificate.
  Configure the MySQL JDBC URL with the TLS options appropriate for your MySQL version
  and certificate authority; do not disable certificate verification.
- Restrict inbound database traffic to the application host/network.
- Use a unique secret per environment and rotate it periodically and immediately after
  any suspected exposure.
- Store credentials in GitHub Actions Secrets or the deployment platform's secret
  manager, never in workflow YAML or source files.
- Back up the database and test restoration procedures.
- Monitor authentication failures and database access; alert on unexpected access.

## Previously committed credential

The repository previously contained a database password in an older commit. Updating
`application.properties` does not erase that value from Git history. Rotate/revoke
that credential at the database server immediately. History rewriting is a separate,
potentially disruptive operation and should be coordinated with collaborators before
force-pushing rewritten history.
