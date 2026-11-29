# Security audit: auth, session, CORS, CSRF, database, secrets

- Date: 2026-11-29
- Auditor: Kuzey
- Base: `origin/test` @ `803819c` (includes merged PR #21: Flyway migrations and anonymous-order 403 fix)
- Branch: `security/audit-auth-session-cors-csrf-db-20261129`
- Method: static review of the code on `test`, automated tests against H2 and embedded Tomcat, plus read-only Railway service metadata (environment names, source branches, private endpoint names and variable *names* only). No Railway variable values, DB values, logs or live app/DB queries were accessed. Nothing was rotated, rewritten, merged or deployed.
- No secret values appear in this document. Secret-shaped findings are reported by commit, path and type only.

Status legend: **VERIFIED** = demonstrated by a test or by reading the code at the cited line. **NOT VERIFIABLE** = depends on live Railway state this audit did not and should not read; the safe way to check is given.

Related, not duplicated here: `docs/ADMIN_AUTH_AND_CORS.md`, `docs/RAILWAY_DATABASE_CONFIG.md`, `docs/SECRET_ROTATION.md`, `docs/GIT_HISTORY_SECRET_AUDIT.md` (2026-11-28 history audit; this report re-ran the scan independently and agrees with it).

## 1. Executive summary

The request path is sound: admin routes are deny-by-default, CSRF is enforced on every state-changing route except the intentionally public anonymous `POST /api/orders`, CORS is an exact-origin allowlist with no wildcard, and the session cookie is HttpOnly, Secure and SameSite=None by default.

The material risk is outside the running code. A Telegram bot token and a PostgreSQL password (host is Railway's public TCP proxy, `*.proxy.rlwy.net`) were committed and remain in the history of `test`, and `master`, `production` and `development` still carry them at the branch tip. Treat both as exposed; rotation is owner-led and has not been done.

Code changes in this PR (small, no behaviour change for valid configuration):
1. Removed the pinned PostgreSQL JDBC driver version 42.6.0; Spring Boot 3.5.3 now supplies 42.7.7.
2. `app.cors.allowed-origins` is validated at startup; a wildcard, path or non-http(s) entry fails startup instead of widening access.
3. New tests: cookie flags on a real server, logout invalidation and CSRF, session-id rotation on login, anonymous/CSRF-only PUT and DELETE on menu items, origin validation.

Overlap with PR #21: none. That PR is already merged into `test`; this PR touches no migration, Flyway, error-dispatch or order code.

## 2. Findings by severity

### High

**H1. Credentials in Git history (Telegram bot token, PostgreSQL password). Status: VERIFIED present in history; liveness NOT VERIFIABLE.**
See section 6. Potentially exposed; owner-led rotation recommended immediately. The database host in the committed URL is the public proxy, so the password is usable from the internet if still valid.

**H2. `master`, `production`, `development` tips still contain literal credentials. Status: VERIFIED.**
`test` tip has none. If Railway deploys from `production` or `master`, those deployments run with committed values. Fix by merging the env-var configuration forward after rotation (do not rewrite history before rotation).

### Medium

**M1. No absolute session timeout; idle timeout only. VERIFIED.** `application.yml:5` sets `timeout: 30m` (idle). A session that is used at least every 30 minutes never expires. Backlog: add an absolute lifetime filter (for example 8 to 12 hours) that invalidates by `session.getCreationTime()`. Not implemented here because it changes admin UX and needs a product decision.

**M2. No login throttling or lockout. VERIFIED by reading `AuthController.java:46-69`.** A single in-memory admin account is guessable by brute force at network speed; BCrypt (default strength 10, `WebConfig.java:33`) only slows it. Backlog: per-IP and per-username attempt limiter, or a reverse-proxy rate limit. Mitigation today: a long random `ADMIN_PASSWORD` (documented).

**M3. Database least privilege and TLS. NOT VERIFIABLE** (see section 5). Config shows the app role must hold DDL rights (Flyway plus `ddl-auto: update`), and nothing in code forces TLS.

**M4. Sessions are in server memory. VERIFIED** (no Spring Session dependency in `pom.xml`). Consequences: every deploy logs the admin out (acceptable), and running more than one replica would break login and CSRF because sessions are not shared. Keep the service at one replica or add a session store.

### Low

**L1. Outdated pinned PostgreSQL driver 42.6.0 (`pom.xml`). FIXED here.** 42.6.0 predates the 42.6.1 fix for CVE-2024-1597 (SQL injection only when `preferQueryMode=simple`, which this app does not set), so practical exposure was low. Resolved driver is now 42.7.7 (`mvn dependency:list`).

**L2. CORS default fallback includes `localhost:4200` and the test origin (`WebConfig.java` `@Value` default; `application.yml:219`).** If `APP_CORS_ALLOWED_ORIGINS` is unset in production, production would trust a localhost origin and the test site. Set the variable explicitly per environment. Backlog: remove the default and fail startup when unset in production (not done: it would break local runs and any environment that currently relies on the default).

**L3. CSRF token is not regenerated at login. VERIFIED.** The session id is rotated (`AuthController.java:57`, test `sessionIdChangesOnLogin`), but the CSRF token created before login survives. Exploitation needs the attacker to already hold the victim's pre-login token, which is only readable via a CORS-allowed origin. Not changed: the frontend and existing tests keep using the pre-login token after login, so rotation is a contract change. Backlog: rotate and return the new token from the login response.

**L4. Public endpoints can be abused for volume.** `GET /api/auth/csrf` creates an HTTP session for any caller, and `POST /api/orders` is open by design with no rate limit. Backlog: rate limiting at the proxy or in a filter.

**L5. Hibernate `ddl-auto: update` plus Flyway (`application.yml:24-30`).** Two schema authorities; `update` can add columns at runtime without review. Left as is because it is PR #21's scope. Backlog: move to `validate` once Flyway covers all tables.

### Informational (no action)
- Login failure message is generic (`AuthController.java:68`); no user enumeration. Missing fields return 400.
- `/error` is `permitAll` and only renders the error body (`WebConfig.java:76`). Spring Boot does not include exception messages by default.
- `spring-boot-devtools` is `optional` runtime and is excluded from the repackaged jar.
- `XSRF-TOKEN` in `deleteCookies` is a no-op: the token lives in the session, not a cookie. Harmless.

## 3. Authentication and authorization (verified)

| Area | Evidence | Status |
|---|---|---|
| Password hashing | BCrypt, `WebConfig.java:33`; plaintext from `ADMIN_PASSWORD` env, hashed at startup, held in memory only (`WebConfig.java:43`) | VERIFIED |
| Fail-closed config | startup assertion if `ADMIN_USERNAME` or `ADMIN_PASSWORD` blank (`WebConfig.java:41-42`) | VERIFIED |
| Deny by default | `anyRequest().hasRole("ADMIN")` (`WebConfig.java:79`); permitAll only for csrf, login, `/error`, `GET /api/menu/**`, `POST /api/orders` (lines 72-78) | VERIFIED |
| Admin-only order read/status | `GET /api/orders`, `PUT /api/orders/{id}/status` fall to `anyRequest`; tests `anonymousCannotListOrUpdate`, `statusUpdateRequiresAdminSessionAndCsrf` | VERIFIED |
| Admin menu writes | POST/PUT/DELETE `/api/menu/**` fall to `anyRequest`; new test `anonymousAndCsrfOnlyCallsCannotUpdateOrDeleteMenuItems` | VERIFIED |
| Anonymous order route | `POST /api/orders` permitAll and CSRF-exempt for that exact method and path only (`WebConfig.java:69,78`); tests `anonymousPostWithBrowserHeadersCreatesOrderWithoutSessionOrCookie`, `csrfExemptionIsLimitedToPostOrders`. Totals are computed server-side. | VERIFIED, behaviour preserved |
| Session fixation | `changeSessionId()` after successful authentication (`AuthController.java:57`); new test `sessionIdChangesOnLogin` | VERIFIED |
| Logout | `POST /api/auth/logout` requires CSRF, invalidates the session, returns 204 (`WebConfig.java:80-83`); new test `logoutInvalidatesSessionAndRequiresCsrf` shows the old session is invalid and gets 403 afterwards | VERIFIED |

## 4. Session, CORS, CSRF

**Session cookie.** `application.yml:3-10`: name `JSESSIONID`, `http-only: true`, `secure: ${SESSION_COOKIE_SECURE:true}`, `same-site: ${SESSION_COOKIE_SAME_SITE:none}`, idle timeout 30m. New test `SessionCookieFlagsTests` starts real Tomcat with the production defaults and asserts `HttpOnly`, `Secure`, `SameSite=None`, `Path=/` on the issued cookie. VERIFIED for defaults. NOT VERIFIABLE for the live service: Railway may override `SESSION_COOKIE_SECURE` or `SESSION_COOKIE_SAME_SITE`. Safe check: after deploy, open the site in a browser, call `/api/auth/csrf`, read the Set-Cookie attributes in DevTools (do not copy the cookie value); or review the two variable names in the Railway dashboard without revealing other values. `SameSite=None` is required while the admin frontend is on a different site than the API; it makes CSRF protection and the origin allowlist the only cross-site defences.

**CORS** (`WebConfig.java:88-103`). VERIFIED:
- Origins: exact list from `APP_CORS_ALLOWED_ORIGINS`, now validated (no wildcard, path or non-http(s); `CorsOriginValidationTests`). Credentials true, so a wildcard would be invalid anyway; startup now refuses it.
- Methods GET, POST, PUT, DELETE, OPTIONS. Headers Content-Type, X-XSRF-TOKEN, X-Requested-With, Accept. Exposed header X-XSRF-TOKEN. Max-age 3600.
- Preflight: allowed origin gets ACAO plus credentials; unknown origin gets no ACAO (`corsAllowsConfiguredOriginWithCredentialsButNotUnknownOrigin`, `corsPreflightForPostOrdersIsAllowedOnlyForConfiguredOrigin`).
- Prod/test separation is by environment variable only; see L2. Live values NOT VERIFIABLE. Check: dashboard view of `APP_CORS_ALLOWED_ORIGINS` per environment, or `curl -i -X OPTIONS -H 'Origin: https://attacker.example' -H 'Access-Control-Request-Method: POST' <api>/api/orders` must return no `Access-Control-Allow-Origin`.

**CSRF** (`WebConfig.java:61-69`). VERIFIED:
- Token stored in the HTTP session, header `X-XSRF-TOKEN`, delivered by `GET /api/auth/csrf` (JSON body).
- Exempt: only `POST /api/orders`. `/api/auth/login` and logout are protected.
- Protected: all other POST, PUT, DELETE, including admin menu and order status routes; authenticated admin without token gets 403 (`authenticatedMutationWithoutCsrfTokenIsRejected`, logout test). Admin browser requests remain protected.

## 5. Railway PostgreSQL connectivity

| Item | Finding | Status |
|---|---|---|
| Config source | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` env vars, no defaults (`application.yml:14-16`); startup fails if missing. Docs reference Railway variables of the `Postgres` service. `.env.example` holds placeholders only. | VERIFIED |
| Railway deployment wiring | The project currently exposes only an environment named `production`; both FE and BE service metadata point to source branch `test`. The BE has private endpoint `menu-go-be-beach`, and Postgres has private endpoint `postgres`. This is platform metadata, not proof of the live `DB_URL` host. **HIGH operational risk:** merging into `test` can update the environment named `production`; separate/rename environments or change branch wiring before relying on branch names as deployment isolation. | VERIFIED from Railway service metadata |
| Which host | Docs use `${{Postgres.PGHOST}}` (private networking). The committed historical URL used the public proxy. Which one the live `DB_URL` uses is not known. | NOT VERIFIABLE |
| TLS | No `sslmode` in code or docs; the pgjdbc default is `sslmode=prefer`, so it will use TLS if the server offers it but does not require it or verify the certificate. | Code VERIFIED; live DB TLS NOT VERIFIABLE |
| Pool and timeouts | No Hikari settings in `application.yml`: Spring defaults (max 10 connections, 30s connection timeout, 30m max lifetime). No socket or login timeout in the URL. | VERIFIED |
| Migrations | Flyway runs at startup with the app role, `baseline-on-migrate` with baseline 0 (`application.yml:23-26`); Hibernate `ddl-auto: update` also runs. So the app role needs CREATE and ALTER rights. | VERIFIED |
| Least privilege | Cannot be established. If `DB_USERNAME` is Railway's default `postgres` superuser, the app has full rights. | NOT VERIFIABLE |

Safe verification (no secret values printed): (a) in the Railway dashboard, check whether `DB_URL` host ends in `.railway.internal` (private) or `proxy.rlwy.net` (public), and whether `DB_USERNAME` is a reference to `PGUSER`; (b) from a trusted shell, `psql "$DB_URL" -c 'select ssl, version from pg_stat_ssl where pid = pg_backend_pid()'` and `select rolsuper, rolcreatedb from pg_roles where rolname = current_user` (outputs are booleans, not secrets; do not echo the environment); (c) to enforce TLS add `?sslmode=require` to `DB_URL` after confirming the server supports it; private-network traffic is not encrypted by default on Railway, so require TLS if compliance demands it.

Recommendation: create a dedicated role for the app, owning only the app schema, and keep superuser credentials out of the service. Add explicit Hikari limits (`maximum-pool-size`, `connection-timeout`) once real load is known. Not changed here: needs live knowledge and risks the migration scope of PR #21.

## 6. Credential rotation and Git history (assessed separately)

### 6A. Credential rotation plan (nothing rotated)

| Secret class | Trigger / evidence | Impact if abused | Rotate? |
|---|---|---|---|
| PostgreSQL password | Committed literal in `application.yml` history; host was the public proxy | Read, modify or delete all menu and order data; superuser may allow more | Yes, immediately (owner) |
| Telegram bot token | Token-shaped literal in `BeachMenuService.java` history | Impersonate the bot, read or post to the linked chat, send spam; reveals chat id | Yes (owner, via BotFather) |
| Admin password (`ADMIN_PASSWORD`) | Env-only; no evidence of exposure | Full admin control | Only if shared or leaked. Sessions end on redeploy anyway. |
| App/session signing secrets | None exist: server-side sessions, no JWT or signing key | n/a | n/a |
| Railway API token / GitHub tokens | No evidence in tracked files or history (scan below). The checkout remote carries an installation-style token; it is not in tracked files | Project or repo takeover | Only if the owner has reason to believe exposure |

Safe sequence for the database (aims at zero downtime, uses a new role rather than changing the live password in place):
1. Owner creates a new role with a strong random password and only the privileges the app needs on the app schema. Do not reuse the old password.
2. Set the new role in the service's `DB_USERNAME` and `DB_PASSWORD` (variables, not Git); redeploy once. Flyway and Hibernate need DDL rights on that schema.
3. Verify health, an order create, and an admin list against the new role. Check connections in `pg_stat_activity` so nothing still uses the old role.
4. Only then change the password of the originally committed role (or drop and replace it), and disable the public TCP proxy if nothing external needs it.
5. Review database logs and backups for access during the exposure window (04-14 onward).
Telegram: create the new token in BotFather, set `TELEGRAM_BOT_TOKEN`, redeploy, send a test notification, then revoke the old token. The sequence is independent of the database.
Rotation first, history rewrite later; rewriting does not cure exposure.

### 6B. Git history risk assessment

Method: regex scan over every commit reachable from all remote branches (90 commits, 0 tags), matching database URLs with credentials, Telegram-token shape, GitHub token prefixes, AWS key ids, private-key headers and `password/token/secret/api-key = value`. Output kept to commit, path and type; values were never printed.

| Type | Path | Commits (hash prefix) | Current or historical |
|---|---|---|---|
| Telegram bot token literal | `src/main/java/com/edsoft/ed/soft/service/BeachMenuService.java` | 32 commits, first `ec0e480` (2026-04-20), last on `test` `9e8414e` (2026-11-28) | Historical on `test`; **current at the tip of `master`, `production`, `development`** |
| PostgreSQL URL and password literals | `src/main/resources/application.yml` | 24 commits, `b5ed99b` (2026-04-14) to `fe080f8` (2026-05-11); last on `test` `958c855` (2026-04-25) | Historical on `test`; **current at the tip of `master`, `production`, `development`** |
| Placeholders and test values | `.env.example`, `src/test/**` (`StrongTestPassword123!`-style test-only passwords, H2 URLs), `mvnw` (false positive) | many | Current, not secrets |

Other checks: no `.env`, `.pem`, `.key`, keystore or private-key files ever tracked (only `.env.example`); `.gitignore` excludes `.env*`, `*.pem`, `*.key`. No GitHub, AWS or Railway token pattern found. Every ref listed above contains the exposed commits. Pull-request refs (`refs/pull/*`) were not scanned.

Assessment: both secrets are potentially exposed and should be treated as compromised until the owner rotates them. Remediation order: owner rotates, then merge env-var config to `master`/`production`/`development`, then a coordinated `git-filter-repo` rewrite per `docs/GIT_HISTORY_SECRET_AUDIT.md` with a freeze, backup bundle and re-clone. Nothing was rewritten, force-pushed or revoked by this audit. Add a secret scanner (gitleaks) to CI as a guard.

## 7. Remediation backlog

| # | Item | Priority | Owner |
|---|---|---|---|
| 1 | Rotate DB password (new-role sequence) and Telegram token | Immediate | Repo/Railway owner |
| 2 | Bring env-var config to `master`, `production`, `development` | Immediate, after 1 | Dev |
| 3 | Verify live: cookie flags, CORS variable values, DB TLS, DB role privileges, DB_URL host (section 4, 5) | High | Owner/dev |
| 4 | Dedicated least-privilege DB role; `sslmode=require` | High | Owner |
| 5 | Absolute session timeout | Medium | Dev, needs product OK |
| 6 | Login rate limit/lockout; rate limit on `/api/auth/csrf` and `POST /api/orders` | Medium | Dev/infra |
| 7 | Remove CORS fallback defaults; fail when unset in production | Low | Dev |
| 8 | Rotate CSRF token on login (frontend contract change) | Low | Dev + frontend |
| 9 | Hikari pool and timeout settings; `ddl-auto: validate` | Low | Dev, after PR #21 settled |
| 10 | Single replica or shared session store | Low | Dev |
| 11 | History rewrite after rotation; gitleaks in CI | Medium | Owner |

## 8. Test evidence

`mvn -B test` on this branch: 42 tests, 0 failures (AuthSecurityIntegrationTests 9, MenuGoApplicationTests 1, SessionCookieFlagsTests 1, CorsOriginValidationTests 2, ErrorDispatchTests 1, ExistingDatabaseMigrationTests 3, FreshDatabaseMigrationTests 2, OrderApiIntegrationTests 17, BeachMenuServiceTest 6). `mvn -B -DskipTests package` builds `demo-0.0.1-SNAPSHOT.jar`.
