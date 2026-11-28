# Secret rotation and deployment checklist

The repository previously contained database credentials in application configuration. Treat the previously committed database password as compromised. Removing it from the current file does not remove it from Git history.

## Database credential rotation

1. Rotate the PostgreSQL user's password in Railway. Do not reuse the previously committed password.
2. Update/verify the backend's `DB_PASSWORD` reference resolves to the current PostgreSQL password. Keep `DB_URL` and `DB_USERNAME` as Railway references to the Postgres service.
3. Verify the backend starts and can read/write the intended database before revoking any old credential that may still be used by another service.
4. Keep secret values out of GitHub, pull requests, chat, and build logs.
5. Review database backups and access logs for unexpected access during the exposure window.

## Telegram credential

The Telegram bot token and chat ID are read from the `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID` environment variables (mapped by `application.yml`). They are intentionally optional: when either value is blank, Telegram notifications are skipped and the application continues to operate. Configure both variables in the deployment environment only after rotating the exposed bot token with BotFather. Never commit or paste the new token into GitHub.

## Git history

Old credentials may remain in earlier commits. After rotating credentials, coordinate repository history cleanup separately (for example, with git-filter-repo), then force-push rewritten refs and ask collaborators to re-clone or carefully rebase. Do not rewrite shared history as part of this configuration PR.

## Rollback

Do not restore the exposed credential during rollback. Keep the rotated credential active and roll back application code/configuration only after confirming compatibility.

## Current deployment note

The Railway backend continues to use `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`. This change adds optional `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID` configuration and does not change production Railway variables or trigger a deployment.
