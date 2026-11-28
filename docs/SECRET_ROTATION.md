# Secret rotation and deployment checklist

The repository previously contained database credentials in application configuration. Treat the previously committed database password as compromised. Removing it from the current file does not remove it from Git history.

## Database credential rotation

1. Rotate the PostgreSQL user's password in Railway. Do not reuse the previously committed password.
2. Update/verify the backend's `DB_PASSWORD` reference resolves to the current PostgreSQL password. Keep `DB_URL` and `DB_USERNAME` as Railway references to the Postgres service.
3. Verify the backend starts and can read/write the intended database before revoking any old credential that may still be used by another service.
4. Keep secret values out of GitHub, pull requests, chat, and build logs.
5. Review database backups and access logs for unexpected access during the exposure window.

## Telegram credential

The Telegram bot token and chat ID are still embedded in application source code and are out of scope for this infrastructure PR. Rotate the token with BotFather, then move the token and chat ID to deployment environment variables in a separate backend security change before enabling Telegram notifications. Never commit or paste the new token into GitHub.

## Git history

Old credentials may remain in earlier commits. After rotating credentials, coordinate repository history cleanup separately (for example, with git-filter-repo), then force-push rewritten refs and ask collaborators to re-clone or carefully rebase. Do not rewrite shared history as part of this configuration PR.

## Rollback

Do not restore the exposed credential during rollback. Keep the rotated credential active and roll back application code/configuration only after confirming compatibility.

## Current deployment note

The Railway backend currently uses `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`. This PR preserves that environment-variable contract and does not change production Railway variables or trigger a deployment.
