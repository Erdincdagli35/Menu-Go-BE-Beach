# Teras Otel — End-of-day QA report

- Date: 2026-11-29
- QA owner: Rüzgar
- Report branch: `qa/eod-qa-2026-11-29`
- Base: `test` @ `c351a6efe33457d7fe03ce17b9af19422f5df16b`
- Scope: today's merged backend order/migration/security changes and frontend visual modernization
- Safety: read-only Railway inspection; no credentials printed, no variables changed, no data mutated by this audit, no merge/deploy performed by QA.

## 1. Executive summary

**Overall: DEV deployment is running; release readiness is conditional, not fully signed off.**

Verified evidence:
- Backend PR #21 (Flyway migration and anonymous order error-dispatch fix), PR #22 (security hardening), PR #23 (six additional order-validation/error tests), and PR #24 (test-report CI result) are merged into `test`.
- Frontend PR #5 (visual modernization) is merged into `test`.
- Backend CI #18: `mvn -B test` — **48 tests, 0 failures, 0 errors, 0 skipped**.
- Frontend CI #16 completed successfully. PR #5 records **56/56 Angular tests** and a successful production build.
- PR #5's Playwright viewport pass covered 390x844, 768x1024, 1440x900 and 1920x1080 with no horizontal overflow and no interactive targets under 44px. Those runs used fixture API responses, not the live backend.
- Railway read-only status at 2026-11-29 14:35 +03:00: latest backend and frontend deployments are `SUCCESS`; PostgreSQL deployment is `SUCCESS`.
- Latest backend runtime log: connected to `postgres.railway.internal:5432`, PostgreSQL 18.7; Flyway validated 3 migrations and reported schema version 2 up to date; Spring Boot/Tomcat started successfully.

**Not signed off:** a real browser-driven end-to-end customer order after the latest backend deployment; browser console inspection; exhaustive post-deploy HTTP 4xx/5xx review; physical-device/accessibility QA; and live failure/recovery scenarios. The automated test suite is H2/MockMvc based, not a live Railway PostgreSQL test.

## 2. Scope and impact analysis

### 2.1 Backend changes

| Change | Affected behavior / API | Risk |
|---|---|---|
| PR #21 — Flyway V1/V2, nullable `table_code`, migration baseline | Startup DB migration; anonymous `POST /api/orders`; `/error` dispatch | High if migration/DB privileges fail |
| PR #21 — error dispatch | Unhandled server errors reach `/error` as 500 rather than being disguised as 403 | Medium |
| PR #22 — auth/session hardening | `GET /api/auth/csrf`, `POST /api/auth/login`, `POST /api/auth/logout`; JSESSIONID and session fixation behavior | High |
| PR #22 — CORS/CSRF | CORS preflight and all cross-origin API calls; only `POST /api/orders` is CSRF exempt | High |
| PR #23 — additional API tests | `POST /api/orders`, `GET /api/orders`, `PUT /api/orders/{id}/status`; validation, content type, pagination, cancellation | Medium |

Relevant API surface:
- Public: `GET /api/menu/**`, `GET /api/auth/csrf`, `POST /api/orders`.
- Authentication: `POST /api/auth/login`, `POST /api/auth/logout` (CSRF protected).
- Admin: `GET /api/orders`, `PUT /api/orders/{id}/status`, menu create/update/delete routes (ADMIN session; mutating routes CSRF protected).
- Error boundary: `/error`.
- CORS methods configured: GET, POST, PUT, DELETE, OPTIONS; exact configured origins only.

### 2.2 Frontend changes (PR #5)

| Screen / route | Affected user flow |
|---|---|
| `/menu/beach` | Customer menu, language switch, category navigation, product cards, cart, responsive order bar |
| Cart / order confirmation state | Quantity changes, note, order submit, success/error feedback |
| `/admin/login` | Labelled form, Enter submit, login error state |
| `/admin/orders` | Order list, filters, pagination, status badges |
| `/admin/product-control` | Product list and actions |
| `/menu/create`, `/menu/edit/:id` | Product form layout, labels, category selector |

PR #5 is described as visual-only: no API, route, model, auth, cart or order logic changes. One UI helper, `scrollToCart()`, and a stray template attribute correction were included.

### 2.3 Change history inspected

- BE PR #21 merged: `803819cd9c4b41be4915160209d7b4585ffcb722`.
- BE PR #22 merged: `e787ee0648b6f593d48ff437521e139b47de800e`.
- BE PR #23 merged: `24cdda85a69d533095b22e2df7321016ff7095a7`.
- BE PR #24 merged: `c351a6efe33457d7fe03ce17b9af19422f5df16b`.
- FE PR #5 merged: `49e65f4963623cccd2d918de3bf49fbde883d0d1`.

## 3. Manual test case matrix

**Execution status for this report:** these are prepared acceptance cases; they were not executed interactively by this QA run. Automated equivalents are marked in section 4. Run the unexecuted cases against the deployed test URLs before release sign-off.

| ID | Scenario | Preconditions | Steps | Expected result |
|---|---|---|---|---|
| ORD-01 | Customer happy path | Menu has an available product; customer logged out | Open menu, add product, change quantity, submit order | 201/created confirmation; order is NEW; server-calculated total and item snapshot are correct |
| ORD-02 | Empty cart | Customer menu open | Submit with no items | Client prevents submit or API returns structured 400; no order persisted |
| ORD-03 | Missing/null items | API test client | POST empty body, missing items, null items, null line | Structured 400; no persistence |
| ORD-04 | Invalid product ID | API test client | POST productId 0, negative, null, unknown | Structured 400/appropriate client error; no persistence |
| ORD-05 | Quantity boundaries | Available product | Try quantity 1, 20, 0, -1, 21 | 1 and 20 accepted; non-positive and >20 rejected |
| ORD-06 | Duplicate product lines | Available product | Submit same product twice with aggregate quantity within and above limit | Duplicate lines merge; aggregate quantity validated |
| ORD-07 | Client price tampering | Known product price | Send forged unit price/total | Server ignores client price; persisted total uses DB price |
| ORD-08 | Out-of-stock product | Product marked `outOfStock=true` | Submit order containing it | Rejected; no order persisted |
| ORD-09 | Note/tableCode boundaries | Available product | Submit 500/501-char note; blank tableCode; 40-char tableCode | 500 accepted, 501 rejected; blank normalized; tableCode capped at 32 chars |
| ORD-10 | Unsupported content type | API test client | POST order as text/plain | Structured 415; no persistence |
| ORD-11 | Order status lifecycle | Admin logged in; NEW order exists | Change NEW→PREPARING→READY→DELIVERED | Each allowed transition succeeds and persists |
| ORD-12 | Cancellation/terminal status | Admin logged in; NEW order exists | Change NEW→CANCELLED then attempt PREPARING | First succeeds; terminal transition rejected with 409 |
| AUTH-01 | Anonymous order listing denied | No session | GET /api/orders | 403; no order data disclosed |
| AUTH-02 | Anonymous status mutation denied | No session | PUT /api/orders/{id}/status | 403 |
| AUTH-03 | Admin login/session | Valid admin credentials | Fetch CSRF, login, inspect cookie/session, fetch orders | Login succeeds; session ID rotates; admin order list accessible |
| AUTH-04 | Invalid login | Logged out | Submit invalid username/password | Generic auth failure; no authenticated session |
| AUTH-05 | Logout invalidation | Admin session + CSRF token | Logout with token, then GET /api/orders | Logout 204; old session invalid; subsequent protected request denied |
| AUTH-06 | Missing CSRF | Admin session | Mutate order/menu without X-XSRF-TOKEN | 403; state unchanged |
| AUTH-07 | CSRF scope | Anonymous browser | POST /api/orders without CSRF; try other mutation without token | Order POST remains public; other mutations remain protected |
| CORS-01 | Allowed origin preflight | Configured FE origin | OPTIONS request for POST /api/orders | 200 with exact ACAO and credentials headers |
| CORS-02 | Untrusted origin | Arbitrary origin | OPTIONS request with Origin https://attacker.example | No ACAO header; browser cannot read response |
| DB-01 | Fresh database migration | Disposable empty PostgreSQL | Start app and inspect Flyway history/schema | V1 then V2 apply; table_code nullable; app starts |
| DB-02 | Legacy database migration | Disposable legacy schema with existing order | Start app with Flyway baseline enabled | Baseline 0, V1 no-op, V2 alters nullability; old order/items preserved |
| DB-03 | DB unavailable/permission failure | Disposable environment only | Start app with unavailable DB or insufficient DDL rights | Startup fails closed; no partially running app; previous healthy deployment remains |
| UI-01 | Menu responsive | Browser/device widths 390, 768, 1440, 1920 | Open /menu/beach, switch language/categories, scroll | No horizontal overflow; cards/nav/order bar usable; no clipped controls |
| UI-02 | Cart actions | Menu with available product | Add/remove items, adjust quantity, note, open/close cart | Totals update; controls work; no stale/duplicate items |
| UI-03 | Customer order submission | Live API and available product | Submit order from cart | Loading state, one request, success confirmation; no duplicate order on double click |
| UI-04 | Order API failure | Test API can return 4xx/5xx | Submit with validation/server failure | Clear error message; cart contents retained; loading state ends |
| UI-05 | Admin login form | Logged out | Submit empty/invalid/valid credentials; press Enter | Validation/error shown; valid login routes to admin |
| UI-06 | Admin orders/status | Admin session and orders | Open list, filter, paginate, change status | Data and status update correctly; unauthorized session redirects/denies |
| UI-07 | Product create/edit | Admin session | Create product, edit fields, save; reload list | Form validates; successful save reflected in list |
| UI-08 | Browser diagnostics | Browser DevTools open | Exercise all above flows | No uncaught console errors; no unexpected 4xx/5xx; no failed asset/API requests |

## 4. Automated tests and execution evidence

### 4.1 Backend

- Workflow: Backend CI #18 — completed, conclusion `success`.
- Command: `mvn -B test`.
- Result: **48 tests, 0 failures, 0 errors, 0 skipped**.
- Baseline: 42 tests; PR #23 added 6 integration tests.
- New test methods:
  - `nullRequestBodyReturnsStructuredBadRequest`
  - `nonPositiveOrMissingProductIdsAreRejectedWithoutPersistence`
  - `noteAndTableCodeLengthBoundariesAreNormalized`
  - `unsupportedContentTypeReturnsStructured415`
  - `cancellationIsAllowedFromNewButTerminalOrdersCannotMoveAgain`
  - `adminOrderListRejectsPaginationLowerAndUpperBoundaries`
- Coverage classes include order API integration, auth/security, service unit tests, CORS validation, cookie flags, error dispatch, and fresh/legacy migration tests.
- No skipped tests reported by CI.
- **Not run by CI:** `mvn -B -DskipTests package`; do not infer a package/build result from the test workflow.
- No JaCoCo line/branch coverage plugin configured; no line-coverage percentage is claimed.
- The DB integration tests use H2 in PostgreSQL mode; not equivalent to exercising Railway PostgreSQL.

### 4.2 Frontend

- Workflow: Frontend CI #16 — completed, conclusion `success`.
- PR #5 records: `ng test` (Karma/ChromeHeadless) **56/56 passed** and production `ng build` succeeded.
- Playwright visual viewport matrix in PR #5: 390x844, 768x1024, 1440x900, 1920x1080; no horizontal overflow and no buttons/links/inputs below 44px in the recorded scan.
- These Playwright runs fulfilled API calls with fixture JSON. They verify UI rendering/layout against fixtures, **not** the live backend or live data.
- Runtime route `/menu/edit/:id` was not exercised: PR #5 notes `MenuEditComponent` is not declared in `AppModule` (pre-existing issue). Treat this as an outstanding route verification/defect.
- Headless Chromium font fallback for Turkish glyphs (İ, ş, ₺) was noted in the PR; real-device typography still needs manual confirmation.

### 4.3 End-to-end status

- **Passed:** automated backend integration/security/migration tests and frontend unit tests/build.
- **Passed with fixtures:** responsive Playwright visual pass.
- **Not run:** a live browser E2E test that creates a real order, confirms it appears in the live admin list, updates its status, and verifies the UI after refresh.
- **Not run:** browser console audit and a systematic network panel audit across all flows.
- **Not run:** live negative DB permission/network failure tests.

## 5. Live Railway / runtime verification

Read-only inspection at 2026-11-29 14:35 +03:00:

| Component | Latest deployment | Evidence |
|---|---|---|
| Backend | `eac7e792-4755-4087-b951-2b80d3338298` — SUCCESS | Booted; PostgreSQL private endpoint connected; Flyway validated 3 migrations; schema version 2 up to date; Tomcat started |
| Frontend | `69b33538-40ef-4573-9c69-fc34ad669abc` — SUCCESS | Latest deployment from FE `test` branch |
| PostgreSQL | `5f57a0f4-474d-459a-93a2-f92c91828a5f` — SUCCESS | Railway reports deployment SUCCESS |

Backend startup log:
- JDBC host shown as `postgres.railway.internal` (private Railway network).
- PostgreSQL server version 18.7.
- Flyway: 3 migrations validated; current schema version 2; no pending migration.
- Spring Boot and Tomcat started.

**Compatibility warning:** Flyway logs that PostgreSQL 18.7 is newer than its tested support ceiling (17). It did validate the configured migrations and startup succeeded, but upgrade Flyway to a version that explicitly supports PostgreSQL 18 before relying on future migrations without qualification.

Deployment topology warning from PR #22 remains: Railway has one environment named `production`, while FE and BE source branch is `test`. This is a deployment-isolation risk, not a runtime failure. Do not assume the branch name protects production.

The earlier customer order 403s in Railway HTTP logs occurred before the PR #21 database fix was deployed; their root cause was the legacy `table_code NOT NULL` constraint and error forwarding. They are historical failures, not evidence of a current failure. Latest runtime logs show the app connected and schema version 2.

## 6. Defects, risks and severity

| ID | Severity | Finding | Reproduction / expected vs actual | Status |
|---|---|---|---|---|
| QA-01 | P1 | Live customer-to-admin E2E not yet demonstrated after today's merge | Submit an order from live FE; expected it appears in admin orders and status can be updated. No post-deploy browser run captured in this audit, so actual result is unknown. | Open verification |
| QA-02 | P1 | `/menu/edit/:id` runtime route not verified; component missing from AppModule declarations per FE PR #5 | Navigate directly to /menu/edit/{id}; expected edit form renders. PR states route was not exercised and component is not declared. | Pre-existing issue / investigate |
| QA-03 | P2 | Flyway/PostgreSQL version compatibility warning | Startup logs show PostgreSQL 18.7 beyond Flyway's tested support ceiling of 17. Expected supported DB version; actual warning while startup succeeds and migrations validate. | Open compatibility risk |
| QA-04 | P2 | Browser console and exhaustive network failure audit not captured | Exercise all customer/admin screens with DevTools; expected no console errors or unexpected 4xx/5xx. This audit did not run that browser inspection. | Open verification |
| QA-05 | P2 | Max order line boundary (50/51) and null/negative product-price cases remain untested | Submit 50 then 51 distinct order lines; submit product with null/negative price in disposable test DB. Expected documented validation; actual not tested. | Test gap |
| QA-06 | P2 | No package build command in backend CI workflow | CI executes tests but not `mvn -B -DskipTests package`; packaging result is unknown from CI. | Pipeline gap |
| QA-07 | P2 | Stock is boolean `outOfStock`, not quantity inventory | No quantity decrement, reservation, concurrent depletion or negative-stock behavior exists to test. Do not report these as supported. | Product/model limitation |
| QA-08 | P3 | Turkish glyph fallback in headless screenshots | Headless environment showed fallback font for İ, ş and ₺; real device rendering not yet confirmed. | Visual follow-up |

No new reproducible application defect was established by the evidence gathered in this QA run. QA-01/04 are verification gaps, not confirmed failures. QA-02 is the only explicitly documented existing route defect/risk.

## 7. Release / dev readiness

- **DEV:** deployed and running based on latest Railway deployment states and backend startup logs.
- **Automated regression:** PASS for current recorded CI (48 BE tests; FE CI success and 56/56 tests).
- **UI responsive evidence:** PASS with fixture data for four viewport sizes.
- **Release:** **Not fully QA-approved** until QA-01, QA-02 and QA-04 are resolved or explicitly accepted; PostgreSQL 18/Flyway compatibility should be addressed before additional schema work.

## 8. Tomorrow's first actions

1. Run live browser E2E on the deployed FE/BE: anonymous menu → add item → submit order → admin login → order visible → status update → refresh and verify persistence.
2. Fix or formally defer `/menu/edit/:id` route registration, then add a route-level test.
3. Capture browser console and network results for customer menu, cart/order submit, admin login, orders and product create/edit.
4. Add tests for 50/51 order-line boundary and null/negative product price; decide and document cancellation rules after PREPARING/READY.
5. Add backend package verification to CI (`mvn -B -DskipTests package`).
6. Align Flyway version support with PostgreSQL 18.7; rerun fresh and legacy migration tests.
7. Resolve Railway environment/branch isolation before treating `test` as a safe staging lane.

## 9. Constraints and exclusions

- This QA run did not launch an interactive browser or inspect a live browser console.
- No live order was created or mutated as part of this report.
- UI Playwright evidence from PR #5 used fixture API responses; it is not live E2E evidence.
- No direct DB queries were run; the DB evidence comes from application startup logs and Railway deployment metadata.
- The cloud QA agent could not be started because the workspace agent usage limit was reached; this report was prepared from GitHub PR/CI records and read-only Railway evidence instead.
- No secrets or credential values are included.
