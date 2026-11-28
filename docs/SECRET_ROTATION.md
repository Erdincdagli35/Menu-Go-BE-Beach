# Secret rotation and deployment checklist

This repository previously contained database credentials in application configuration.
Treat the previously committed database password as compromised. Removing it from the
current file does not remove it from Git history.

## Required operator actions before deploying this branch

1. Create a new database credential in the hosting provider or rotate the existing
   database user's password. Do not reuse the previously committed password.
2. Revoke the old credential after the new credential has been verified.
3. Configure these variables in the backend deployment environment:
   - `DB_URL`: full JDBC URL, for example `jdbc:postgresql://HOST:PORT/DATABASE`
   - `DB_USERNAME`: database username
   - `DB_PASSWORD`: newly rotated database password
4. Keep values out of GitHub, issue comments, pull requests, chat, and build logs.
5. Verify the service starts and can read/write the intended database before promoting
   the deployment.
6. Review database backups and access logs for unexpected access during the exposure
   window.

## Telegram credential

The Telegram bot token is currently embedded in application source code. This PR does
not change that Java implementation. Rotate the token with BotFather, then have the
backend change move the new token and chat ID to deployment environment variables
before enabling Telegram notifications again. Never paste the new token into GitHub.

## Git history

The old credentials may remain in earlier commits. After rotation, repository history
cleanup must be coordinated separately (for example, using git-filter-repo), followed
by force-pushing rewritten refs and asking collaborators to re-clone or carefully
rebase. Coordinate this as a dedicated maintenance operation; do not rewrite shared
history as part of this configuration PR.

## Rollback

Do not restore the exposed credential during rollback. Keep the new credentials active
and roll back application code/configuration only after confirming compatibility.
