# Railway database configuration

The Spring Boot service reads database connection settings from required environment variables.
Do not commit database hosts, usernames, passwords, or Railway-generated credentials.

Configure these variables on the `Menu-Go-BE-Beach` service in the target Railway environment:

| Variable | Railway value |
| --- | --- |
| `DB_URL` | `jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}` |
| `DB_USERNAME` | `${{Postgres.PGUSER}}` |
| `DB_PASSWORD` | `${{Postgres.PGPASSWORD}}` |

These are Railway variable references to the `Postgres` service. They keep application traffic on Railway's private network and avoid embedding credentials in source control.

Before deploying:
1. Confirm the PostgreSQL service is named `Postgres` in the same project and environment.
2. Add the three references to the backend service in that environment.
3. Rotate any database credential that has previously been committed to Git.
4. Confirm all three variables resolve, without copying their values into logs or pull requests.
5. Deploy the backend and verify its startup logs and database connectivity.

For local development, set `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` in an untracked environment or IDE run configuration. Never commit a real `.env` file.
