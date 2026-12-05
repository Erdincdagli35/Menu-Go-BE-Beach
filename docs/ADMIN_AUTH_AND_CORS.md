# Admin authentication, session and CSRF configuration

## Authentication model

The application has one in-memory administrator account. No public registration or database-backed user table is introduced.

Required runtime environment variables:
- `ADMIN_USERNAME`: administrator login name.
- `ADMIN_PASSWORD`: administrator password. Use a unique, long random value and store it only in the deployment secret manager.
- `APP_CORS_ALLOWED_ORIGINS`: comma-separated exact frontend origins (scheme + host + optional port; no path or trailing slash).
- `SESSION_COOKIE_SECURE`: keep `true` in HTTPS deployments. Set `false` only for local HTTP development.
- `SESSION_COOKIE_SAME_SITE`: keep `none` for cross-site HTTPS deployments. For local HTTP development, use `lax` together with `SESSION_COOKIE_SECURE=false`.

The application fails startup if the administrator username or password is missing. The password is BCrypt-encoded in memory at startup; it is not stored in the repository or database. Do not put real credentials in this file, GitHub, logs, or test output.

The existing database contract remains `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`.

## Endpoint policy

| Endpoint | Access |
|---|---|
| `GET /api/auth/csrf` | Public; issues the CSRF cookie and returns the request token |
| `POST /api/auth/login` | Public, but CSRF token required |
| `POST /api/auth/logout` | Authenticated ADMIN + CSRF |
| `GET /api/menu/**` | Public read-only menu access |
| `POST /api/menu/**`, `PUT /api/menu/**`, `DELETE /api/menu/**` | Authenticated ADMIN + CSRF |
| `POST /api/orders` | Public and CSRF-exempt (anonymous QR customers); CORS allow-list still applies. Only this method+path is exempt |
| `GET /api/orders`, `PUT /api/orders/{id}/status` | Authenticated ADMIN (PUT also needs CSRF) |
| `/error` | Public (renders the error body only) |
| Other endpoints | Authenticated ADMIN |

### Why `/error` is public (anonymous 403 that was really a 500)

Spring Boot forwards an unhandled exception to `/error` as a container ERROR dispatch, and Spring Security filters that dispatch again. With `anyRequest().hasRole("ADMIN")`, `/error` was denied for anonymous callers, so any 500 on a public endpoint was rewritten into an empty 403. This is what the QR menu showed as "Oturumunuz yetkili degil": `POST /api/orders` passed security, then failed inserting into a Postgres table whose `table_code` was still `NOT NULL`, and the resulting 500 came back as 403. Permitting `/error` returns the true status. It does not open any route: protected routes are still denied before the controller runs. Regression tests: `ErrorDispatchTests` (real embedded Tomcat; MockMvc does not do the ERROR dispatch), the migration tests, and the anonymous cases in `OrderApiIntegrationTests`. The underlying schema problem is fixed by Flyway migration V2 (see `docs/ORDER_API.md`, "Database and migrations").

Diagnosis tip: a 403 with an empty body on an endpoint that should be public usually hides a 500; check the deploy logs for the exception at the same timestamp.

A successful login rotates the session identifier. The session cookie is HttpOnly, Secure in production, SameSite=None for credentialed cross-origin frontend requests, and expires after 30 minutes of inactivity.

## Frontend request sequence

1. Before login, call `GET /api/auth/csrf` with `withCredentials: true`.
2. Read the returned `token` and send it as the `X-XSRF-TOKEN` header on `POST /api/auth/login`. Include `withCredentials: true`.
3. Keep credentials enabled for subsequent API calls so the browser sends `JSESSIONID`.
4. Send the current CSRF token in `X-XSRF-TOKEN` for every state-changing request (POST/PUT/DELETE), including logout.
5. On a CSRF failure (403), fetch `GET /api/auth/csrf` again and retry only after the UI has handled the error. On 401/403, do not assume the user is authenticated.

Example Angular request options:
```ts
{ withCredentials: true, headers: { 'X-XSRF-TOKEN': csrfToken } }
```

Because the frontend and backend may be on different origins, do not assume Angular's built-in same-origin XSRF interceptor will attach this header automatically. The frontend must explicitly send it and include credentials.

## Deployment checklist (not performed by this PR)

1. Confirm the exact production/test frontend origins and set `APP_CORS_ALLOWED_ORIGINS` to those origins only.
2. Set `ADMIN_USERNAME`, `ADMIN_PASSWORD`, and `SESSION_COOKIE_SECURE=true` in Railway.
3. Confirm the database variables remain configured; this PR does not change them.
4. Deploy only after Product Owner approval.
5. Verify login, session persistence, logout, CSRF rejection, and allowed/disallowed CORS origins in the deployed environment.
6. Rotate the admin password through the deployment secret manager if it is exposed; never commit it.

## Verification limits and open risks

- Automated integration tests are included in this PR; run `mvn test` and `mvn package` in CI or a clean checkout before merge.
- Repository configuration confirms the `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` contract only. It does not prove Railway PostgreSQL is reachable.
- No Railway deployment logs, live health endpoint, or Railway variable state was available during this code change. Runtime DB status remains unverified.
- The frontend source is not present in this backend repository. The frontend must implement the request sequence above before admin mutations will work.
- Session idle timeout is 30 minutes. An independent absolute maximum session lifetime and login rate limiting are not implemented in this change.
- The current JPA setting `ddl-auto: update` is unchanged and should be reviewed separately before production.
