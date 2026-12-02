# Security audit: umbrella QR, anonymous session and order access boundaries

- Date: 2026-12-02
- Auditor: Kuzey (Teras Otel security)
- Base: `origin/test` @ `b7d7388`. Branch: `security/kuzey-qr-session-audit`.
- Issues: #8 and #9 overlap (both: authN/authZ, CORS, CSRF, Railway DB check). This report consolidates them for the
  QR/session/order surface and links to `SECURITY_AUDIT_2026-11-29.md` for everything already covered there (credentials in
  history, DB least privilege/TLS, absolute session timeout, CORS defaults, CSRF rotation at login). Those items are not repeated.
- Method: code review of `test` plus automated tests on H2 (MockMvc) and an embedded Tomcat. Only synthetic tokens created inside
  the tests were used.
- **Not done, by instruction:** no Railway variable, credential, database, deployment or the (only, `production`) Railway
  environment was read or changed, so the acceptance test "a real active TEST umbrella QR establishes a constrained session"
  was **not run against a real QR**. The behaviour below is what the code does with a synthetic umbrella; the same checks should be
  repeated against TEST-U01/U02 by someone authorised once a TEST-only environment exists.
- Shared auth/QR/order code is **unchanged** in this PR. Fixes below are proposals for Mira (owner of the order/QR code) to take or reject.
- No secret appears in this document, in the tests or in test output.

## 1. Summary

| Acceptance criterion | Result |
|---|---|
| Active TEST umbrella QR establishes a constrained session | **Not met.** Resolve is stateless and sets no cookie or session (SEC-01). |
| QR token alone does not reveal order history | **Met.** No endpoint accepts a QR token for reading orders; every channel tried returns 403/404. |
| One umbrella/customer cannot access another umbrella's orders | **Met.** Tracking is per-order capability; A's token, A's QR and ID enumeration all fail on B's order. |

The authorization boundaries hold. The gaps are the missing session binding, a 500 on bad QR tokens, and abuse controls.

## 2. Findings

Severity is for the Teras Otel beach deployment as documented, not a generic scale.

### SEC-01 High: a QR scan does not establish any session (critical acceptance not met)
- Evidence: `validQrResolveReturnsOnlyLocationIdentityAndSetsNoCookie`: `GET /api/public/locations/resolve` returns `{id, displayName, locationType}`, no `Set-Cookie`, no server session. `anonymousFlowNeverIssuesACookieOrSession`: order creation and tracking also create none.
- Impact: there is no server-side link between "this browser scanned umbrella A" and later calls. The location is re-asserted by the client on each `POST /api/orders` with the raw QR token. The only per-guest scoping is the order tracking token held in the browser. `docs/UMBRELLA_QR_ORDER_FLOW_DESIGN.md` section 6 says a guest should see only their own orders in their own session; today that is satisfied only through tracking tokens, and a guest has no way to list their orders (no "my orders" capability).
- Remediation (Mira): on successful resolve, create an anonymous session (new session id, HttpOnly, Secure, short TTL such as 4 h, role `GUEST` with no admin authorities) storing only the location id and the ids of orders created in it. Allow `POST /api/orders` with that session instead of re-sending the raw token, keep the tracking token as the per-order capability, and add `GET` of "my orders" filtered by that session. Keep `/api/orders` admin-only. Expected test already written: `qrScanEstablishesConstrainedSessionBoundToOneUmbrella` (currently `@Disabled`).
- Side effects to decide first: CSRF (a session-bound guest needs the CSRF rule on `POST /api/orders`, which is exempt today) and cookie SameSite (default `None`).

### SEC-02 Medium: invalid, rotated or revoked QR token on resolve returns HTTP 500
- Evidence: `QrResolveHttpContractTests` over real Tomcat: `GET /api/public/locations/resolve?token=does-not-exist` returns **500**. Cause: `OrderExceptionHandler` is `@RestControllerAdvice(assignableTypes = OrderController.class)`, so the `OrderException(NOT_FOUND)` thrown from `LocationService.resolve` via `LocationController` is not translated.
- Impact: every customer holding a rotated or deactivated QR sees a server error instead of "QR invalid"; 500s mask real failures in monitoring and add noise. No stack trace or internals reach the client (checked). `POST /api/orders` with a bad QR returns the intended 404.
- Remediation (Mira): add `LocationController.class` to the advice's `assignableTypes` (one line). Enable `invalidQrTokenOnResolveIs404`.

### SEC-03 Low: replay is unrestricted and order creation is not idempotent
- Evidence: `qrTokenReplayIsUnlimitedAndOrderPostIsNotIdempotent`: the same QR resolves any number of times; two identical POSTs create two orders.
- Impact: expected for a static bearer QR (design doc section 5), but a double tap or a retry on a bad network doubles the order. Rotated, revoked and deactivated tokens are rejected for both resolve and ordering (`rotatedQrTokenIsRevokedForResolveAndForOrdering`, `deactivatedUmbrellaQrIsRejected`), so replay after rotation is closed.
- Remediation: client-generated idempotency key stored on the order (unique per location), and a short-TTL guard for identical payloads.

### SEC-04 Medium: anonymous order creation has no rate limit, is CSRF-exempt, and the QR is optional
- Evidence: `anonymousOrderWithoutAnyQrIsAcceptedAndUnbound`: an order with only a free-text `tableCode` equal to an umbrella label is accepted with no location. Existing tests confirm the CSRF exemption is limited to `POST /api/orders`.
- Impact: anyone who can reach the API can flood the kitchen/staff queue with fake orders or impersonate an umbrella label. No data exposure. (Overlaps L4 of the 2026-11-29 audit; this adds the optional-QR angle.)
- Remediation: require a valid QR or guest session for orders once the venue flow no longer needs the legacy table-code path; rate limit per IP and per location at the proxy or a filter; flag orders without a location in the staff UI.

### SEC-05 Low: no throttling on QR resolve or tracking
- Evidence: `invalidTokenGuessingIsNotThrottledButAlwaysUniform`: 60 bad guesses all return the same 404 message. Tokens are 256-bit (`qrTokensAreHighEntropyAndUnique`), so guessing is infeasible; the risk is availability and log noise. Error text is identical for a wrong tracking token and a non-existent order (`trackingErrorsDoNotRevealWhetherAnOrderExists`), so there is no enumeration oracle.
- Remediation: proxy-level rate limit.

### SEC-06 Medium: no admin login throttling (carried over from M2, 2026-11-29)
- Evidence: `adminLoginBruteForceIsNotLockedOut`: 25 wrong passwords still return 401 and the correct password then succeeds. Remediation as in M2.

### SEC-07 Low: QR token travels in the query string
- Evidence: `SensitiveLoggingDebugProbeTests` prints `SEC-07 QR token ... in DEBUG log: true` (web DEBUG logging). It is not logged at the default level (`secretsAndTokensNeverAppearInApplicationLogs`). Query strings also reach reverse-proxy/access logs and browser history, by design of a QR URL.
- Remediation: move resolve to `POST` with the token in the body or a header (the order tracking token already uses a header), and keep DEBUG off in production.

### SEC-08 Low (only when DEBUG is enabled): the admin password and CSRF token are written to logs
- Evidence: with `logging.level.org.springframework.web=DEBUG` over real HTTP, `RequestResponseBodyMethodProcessor` logs `LoginRequest[username=admin, password=<plaintext>]` (the record's generated `toString`) and the body of `/api/auth/csrf`. Probe output: `SEC-08 login password in DEBUG log: true`, `CSRF token ... true`. The issued order tracking token was not logged because Spring truncates long values at 100 characters; that is incidental, not a control.
- Not logged at default INFO (verified). Tracking token supplied in the request header is not logged even at DEBUG/TRACE.
- Remediation: override `LoginRequest.toString()` to mask the password; do not enable web DEBUG in production. Enable `loginPasswordIsNeverLoggedAtDebug` with the fix.

### SEC-09 Informational: a client-supplied (invalid) `JSESSIONID` value is logged at DEBUG by `SessionManagementFilter`. Same mitigation as SEC-08.

## 3. Controls verified (all pass, see `QrSessionSecurityTests`)

- QR token is not accepted as credential on `/api/orders`, `/api/admin/**`, in `Authorization`, cookies, tracking header or query (`qrTokenAloneNeverRevealsOrderHistory`, `qrTokenIsNotAnOrderTrackingCredential`).
- Malformed, empty, oversized (>128), SQL/XSS/path-traversal-like and unicode QR tokens are rejected with no internals in the message.
- Rotated, deactivated tokens rejected for resolve and for ordering; tokens are 256-bit, hashed at rest (SHA-256).
- Tracking tokens: header-only, per order, expire (7 days) and can be revoked; expired/revoked/missing/wrong/oversized/query-param are all 404 with the same body; the response contains only `id, status, createdAt, updatedAt`.
- Cross-umbrella: A's tracking token and A's QR cannot read B's order and vice versa; unauthenticated ID enumeration yields 404; a client cannot rebind an order to another umbrella via extra JSON fields (`locationId`, `location`) or a spoofed `tableCode`; admin list is the only cross-umbrella view and requires ADMIN.
- CSRF: PUT status, POST/DELETE admin locations, QR rotation, login and logout reject missing, empty, bogus and another session's token; a valid token without authentication is still 403; rejected calls had no side effect; logout invalidates the session.
- CORS: unlisted, `null`, suffix-lookalike and wrong-port origins get 403 on resolve, tracking and preflight; the configured origin gets exact-origin `Allow-Origin` with credentials, never `*`; unlisted methods/headers are rejected.
- Logging at default level: QR token, tracking token, wrong tokens, admin password, wrong password, CSRF token not present in application output.

## 4. Railway database (issue #8 item 5 / #9 item 5)
Static only: `application.yml` reads `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (contract unchanged); Flyway migrations V1-V4 apply to an empty and a legacy-shaped database on H2. A live Railway PostgreSQL connection, variable existence, startup logs and health were **not** checked: the only Railway environment is `production` and was off limits for this task. Do not read that as "connection verified".

## 5. How to run
```
mvn -B test -Dtest='QrSessionSecurityTests,QrResolveHttpContractTests,SensitiveLoggingDebugProbeTests'
mvn -B test    # whole suite
```
Three tests are `@Disabled` and encode the target behaviour for SEC-01, SEC-02 and SEC-08; enable each with its fix.

## 6. Coordination
Mira owns the order/QR implementation. SEC-01 (session design) needs her decision before any code change, SEC-02 is a one-line fix, SEC-04 and SEC-03 need a product decision on the legacy table-code flow. This PR deliberately changes none of it.
