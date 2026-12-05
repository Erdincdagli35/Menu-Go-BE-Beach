# Umbrella QR customer journey — QA acceptance plan

- Owner: Rüzgar (QA) · Date: 2026-12-02 · Base: `test` @ `b7d7388` · Issue: #5
- Journey: scan a TEST umbrella QR → resolve umbrella → anonymous customer → menu → basket → create order → order is attached to the correct umbrella.
- Safety: automated tests use an in-memory H2 database created by the test class. They create no QR/location records in Railway, run no migration there, and touch no production branch or data. Manual cases below are planned only and must run against the `test` environment with a human-approved TEST-U01..U03 set.
- Scope of code inspected: `LocationController/Service`, `OrderController/Service/Dtos`, `WebConfig`, `V3__umbrella_qr_and_order_tracking.sql`, `docs/ORDER_FLOW_SPEC.md`, `docs/UMBRELLA_QR_ORDER_FLOW_DESIGN.md`. Mira's backend work is already merged into `test` (PR #27); no open PRs existed when this was written, so the new test file overlaps nothing. The Angular frontend (Ekin) lives in a different repository and was not inspected; its cases are manual (section 5).

## 1. Current contracts under test

| Step | Endpoint | Contract |
|---|---|---|
| Resolve QR | `GET /api/public/locations/resolve?token=` | Public. 200 `{id, displayName, locationType}`; token ≤128 chars, SHA-256 hashed lookup; revoked/unknown/inactive → intended 404 |
| Menu | `GET /api/menu/beach?lang=` | Public. List of `{id,name,description,price,category,imageUrl}`. No availability field |
| Create order | `POST /api/orders` | Public, CSRF-exempt, no session/cookie. Body `{locationToken?, lang?, note?, tableCode?, items[{productId,quantity}]}`. Location derived server-side from `locationToken`; price/name/total from DB. 201 returns `locationName` and one-time `trackingToken` |
| Track | `GET /api/orders/public/{id}/status` + header `X-Order-Tracking-Token` | Public; token scoped to one order; 7-day expiry; returns `{id,status,createdAt,updatedAt}` only |
| Staff | `GET /api/orders`, `PUT /api/orders/{id}/status`, `/api/admin/locations/**` | ADMIN session; mutations need `X-XSRF-TOKEN` |

"Anonymous session": the backend has no customer session. The anonymous customer is stateless; the QR token identifies the umbrella and the per-order tracking token is the only customer credential. A per-device customer session (spec decisions #07/#08) is not implemented.

## 2. Executable automated suite

File: `src/test/java/com/edsoft/ed/soft/order/UmbrellaCustomerJourneyAcceptanceTests.java` (tag `qa-acceptance`, 47 tests, TEST-U01/U02/U03 created in H2 only).

Run only this suite: `mvn -B test -Dtest=UmbrellaCustomerJourneyAcceptanceTests`
Run everything: `mvn -B test`

| ID | Type | Case | Expected |
|---|---|---|---|
| P01 | Positive | Full journey on U02 | resolve → menu → order 201; DB `location_id` = resolved U02; staff list and tracking work; no `Set-Cookie` |
| P02–P03 | Positive | U01/U02/U03 resolve to own label; tokens distinct, ≥256-bit base64url | pass |
| P04 | Isolation | Orders from U01×2, U03×1 | stored only under their own umbrella, none under U02 |
| P05 | Isolation | Two devices at one umbrella | separate order ids and tracking tokens; A cannot read B |
| P06 | Positive | `lang=EN` snapshot, server price | name/price from DB |
| N01–N03 | Negative | unknown, malformed, XSS/SQL-like, blank, over-128, numeric id, wrong case, padded, truncated, extended token | rejected |
| N04 | Negative | Disabled umbrella | resolve and order rejected, no order saved; siblings still work |
| N05 | Negative | Rotated/revoked QR | old rejected, new works |
| N06–N07 | Negative | Rotate on inactive location → 409; order with forged/over-long token → 404, nothing saved | pass |
| N10 | Negative | Empty / null / missing basket | 400, nothing saved |
| N11 | Negative | Out-of-stock, unknown, deleted, flipped-to-sold-out product (with a valid line) | 422, no partial order |
| N12 | Negative | Quantity 0, −1, 21, int max, overflow, string, null, bool, array, object | 400 |
| B01 | Boundary | qty 1 and 20; 50 vs 51 lines; merged duplicates 20 vs 21 | accepted / rejected at the edge |
| B02–B03 | Boundary | note 500/501; productId 0, −1, string, Long.MAX | 201/400; 400/422 |
| S01 | Security | Forged `price`, `unitPrice`, `lineTotal`, `total`, `totalAmount`, `status`, `id`, `name` | all ignored; total 25.00 from DB |
| S02–S03 | Security | Valid U01 QR plus `locationId`/`location`/`tableCode` for U02/U03; numeric id or display name as token | order stays U01; id/name rejected |
| S04–S05 | Security | Tracking token across orders/umbrellas, QR as tracking token, header missing/blank, token in query | 404; response has only `id,status,createdAt,updatedAt` |
| S06 | Security | DB stores only 64-char SHA-256 hashes | pass |
| S07–S08 | Security | Admin location endpoints and order list/status: anonymous, admin without CSRF, tracking token | 403 |
| S09–S10 | Security | CORS foreign origin on resolve and order; error bodies do not echo token or stack | 403; clean |
| E01 | Expiry | QR disabled between scan and submit | 404, nothing saved |
| E02–E05 | Expiry | Tracking token expired / revoked / 7-day lifetime; order survives QR rotate+deactivate | 404 / 404 / 7d / 200 |
| E06–E07 | Expiry | Admin session invalidated → 403; customer path creates no server session | pass |
| F01–F02 | API failure | Malformed JSON, wrong Content-Type, empty body, wrong methods, non-numeric order id | structured 4xx |
| I01 | Concurrency | 6 parallel orders across U01/U02 | 6 created, 3 per umbrella, none cross-attached |

### Known gaps pinned by `knownGap_*` tests (green on purpose; flip when fixed)

| ID | Finding | Severity | Evidence / expected fix |
|---|---|---|---|
| F-01 / G07 | Scanning an invalid, revoked or disabled QR through `resolve` throws an unhandled `OrderException`. `OrderExceptionHandler` is limited to `OrderController`, so a deployed server answers 500 instead of the intended 404. `POST /api/orders` with the same bad token correctly returns 404. | High (the customer's first step on a bad QR) | In test: `ServletException` caused by `OrderException(404)`. Fix: add `LocationController` to the advice, then assert 404 + `messages`. Not fixed here: production source is out of scope |
| G01 | No idempotency: the same payload, or the same `Idempotency-Key`, submitted twice creates two orders (spec #31). | High (double-tap/retry means double orders) | Needs product decision: key in body or header |
| G02 | `POST /api/orders` without a valid `locationToken` (absent, empty, blank) returns 201 with no umbrella (spec #41 says QR required). Staff cannot tell where to deliver. | High | Decide: reject, or accept as "unlocated" and flag in the staff UI |
| G03 | Public menu returns sold-out products with no availability field, so the UI cannot disable them; the customer learns at submit (422). | Medium | Expose `outOfStock`/`available` |
| G04 / G08 | Fractional numbers are truncated: `quantity 1.9` becomes 1; `productId N.5` becomes product N. | Medium | Disable Jackson `ACCEPT_FLOAT_AS_INT` for these DTOs |
| G05 | No customer session entity or endpoint (spec #07/#08/#49) | Info | Planned feature |
| G06 | `resolve` returns the numeric database id; harmless today because it is never accepted as proof (S02/S03), but unneeded | Low | Optional |

Also observed, not asserted: `LocationService.rotate/deactivate` load every token row with `tokens.findAll()`; this scales with total tokens, not per location.

## 3. Not covered by the executable suite

- Real PostgreSQL / Railway behaviour (suite is H2 in PostgreSQL mode).
- Rate limiting and anomaly detection on resolve/order (not implemented).
- Real HTTP 500 body for F-01 (shown through MockMvc, consistent with `ErrorDispatchTests`; not run against a live server).
- The 30-minute servlet session timeout itself (simulated by invalidating the session).
- Frontend, browser, camera/QR scanning, accessibility, device matrix.

## 4. Manual planned tests (not run)

Prerequisites: a human-approved TEST set U01–U03 in the `test` environment created through the admin API by someone authorised, and printed or on-screen QR codes. QA does not create these records.

| ID | Steps | Expected |
|---|---|---|
| M01 | Scan U01 QR with a phone camera | Menu opens, label "Şemsiye 01" visible |
| M02 | Add 2 items, submit | Confirmation shows U01; staff panel shows U01; U02/U03 show nothing |
| M03 | Scan a disabled or revoked QR | Friendly error, no 500 or blank page (F-01) |
| M04 | Double-tap Submit, then reload and resubmit | Document the result (G01) |
| M05 | Put an item in the basket, then have staff mark it sold out, then submit | Clear message; basket kept |
| M06 | Kill network on submit, then restore | Error shown, basket intact, no duplicate on retry |
| M07 | Copy U01's URL to another phone | Works (bearer token); UI/staff process does not claim physical presence |
| M08 | Open the order link on a second device without the tracking token | No status shown |
| M09 | Check 390×844 and 1280×800, browser console, network tab | No console errors, no 4xx/5xx beyond expected |

## 5. Exit criteria

- `mvn -B test` is green (98 tests at the time of writing: 51 existing + 47 new).
- F-01, G01 and G02 have an owner and a decision before QR codes are printed.
- Manual M01–M09 are run after Ekin's frontend is on `test` and the app is verified UP; results are reported separately, as Issue #5 requires.
