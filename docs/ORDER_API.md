# Order API contract (for the Angular frontend)

Base path `/api/orders`. JSON only (`Content-Type: application/json`). Money is a decimal number with 2 decimals; currency is the menu's (no conversion).
Auth/CSRF/CORS follow `docs/ADMIN_AUTH_AND_CORS.md`: admin calls need `withCredentials: true` (JSESSIONID) and, for PUT, the `X-XSRF-TOKEN` header from `GET /api/auth/csrf`.

| Endpoint | Access |
|---|---|
| `POST /api/public/customer-sessions` | Public, CSRF-exempt. Exchanges a scanned umbrella QR token for a customer session token |
| `POST /api/orders` | Public + `X-Customer-Session` header (customer session from a verified QR). CSRF-exempt; CORS origin allow-list still applies |
| `GET /api/orders` | ADMIN session (anonymous: 403) |
| `PUT /api/orders/{id}/status` | ADMIN session + CSRF header (otherwise 403) |

## Customer journey (QR to order)
1. The QR on the umbrella opens `<frontend>/menu/beach?spot=<qrToken>`. The frontend reads `spot`, then removes it from the address bar.
2. Optional: `GET /api/public/locations/resolve?token=<qrToken>` -> `200 {"id","displayName","locationType"}` to show "Şemsiye 12".
3. `POST /api/public/customer-sessions` `{"qrToken":"<qrToken>"}` -> `201 {"sessionToken":"<opaque>","location":{"id","displayName","locationType"}}`. The `sessionToken` is shown once; the server stores only its SHA-256. Keep it in `sessionStorage`/`localStorage`, never in a URL or log.
4. `GET /api/menu/beach?lang=TR` (public, unchanged) renders the menu.
5. `POST /api/orders` with header `X-Customer-Session: <sessionToken>` and the cart. The **umbrella is taken from the session**; the body never carries it.

The QR token, the customer session token and the order `trackingToken` are three different capabilities. A session stops working (401) when its QR is rotated/revoked, its umbrella is deactivated, or the session is revoked. Rotating a QR therefore ends every session started from the old QR.

Contract status: **proposed for Ekin (frontend) review; not yet consumed by the Angular app.** Breaking change for the current frontend: with `app.orders.require-customer-session=true` (default; env `APP_ORDERS_REQUIRE_CUSTOMER_SESSION`) an order without a valid session is rejected with `401`. `false` restores the old anonymous behaviour (no umbrella bound) as a temporary rollout switch. The old body field `locationToken` is removed; unknown body fields (`locationToken`, `locationId`, `price`, `total`...) are ignored.

## Table / QR location
`tableCode` is **optional**. The frontend omits it entirely; no table or QR validation applies and it never blocks an order. If a client still sends one it is stored trimmed (blank becomes absent, longer than 32 chars is cut to 32). Orders without it return `"tableCode": null`; admin UIs should show a neutral placeholder (e.g. "-").

## POST /api/orders
Request (`tableCode`, `lang` and `note` optional; `lang` picks the language of the snapshotted product name, default `TR`, falls back to the first translation):
```json
{ "lang": "EN", "note": "No ice",
  "items": [ { "productId": 3, "quantity": 2 }, { "productId": 7, "quantity": 1 } ] }
```
Any other fields (`price`, `total`, `name`...) are ignored; name, price and totals come from the database.
Rules: 1-50 lines, `quantity` 1-20 (duplicate products are merged; merged total also max 20), `note` max 500 chars.

Header: `X-Customer-Session: <sessionToken>` (required by default). CORS allows this header.

`201 Created` (`locationName` is the umbrella from the session; `trackingToken` is returned once and only for this order):
```json
{ "id": 41, "tableCode": null, "locationName": "TEST-U01 - Şemsiye 01", "trackingToken": "<opaque>", "status": "NEW", "note": "No ice",
  "totalAmount": 125.00, "createdAt": "2026-11-29T10:15:30.123Z", "updatedAt": "2026-11-29T10:15:30.123Z",
  "items": [
    { "id": 80, "productId": 3, "productName": "Coffee", "unitPrice": 12.50, "quantity": 2, "lineTotal": 25.00 },
    { "id": 81, "productId": 7, "productName": "Burger", "unitPrice": 100.00, "quantity": 1, "lineTotal": 100.00 } ] }
```

## GET /api/orders?status=NEW&page=0&size=20
`status` optional (case-insensitive), `page` >= 0, `size` 1-100. Newest first.
```json
{ "content": [ { ...order as above... } ], "page": 0, "size": 20, "totalElements": 1, "totalPages": 1 }
```

## PUT /api/orders/{id}/status
Request: `{ "status": "PREPARING" }` -> `200` with the updated order.
Statuses: `NEW`, `PREPARING`, `READY`, `DELIVERED`, `CANCELLED`.
Allowed transitions: NEW -> PREPARING | CANCELLED; PREPARING -> READY | CANCELLED; READY -> DELIVERED | CANCELLED. DELIVERED and CANCELLED are final.

## Errors
All errors from these endpoints:
```json
{ "status": 422, "error": "Unprocessable Entity", "messages": ["Product 9 is not available"] }
```
| Code | When |
|---|---|
| 400 | malformed JSON, missing/empty `items`, quantity out of 1-20, bad `status`/`page`/`size` |
| 403 | `GET`/`PUT` without an ADMIN session, `PUT` without a CSRF token, or an `Origin` outside `APP_CORS_ALLOWED_ORIGINS` ("Invalid CORS request"). Never returned for `POST /api/orders` because of a server error |
| 500 | unexpected server/database failure (e.g. a legacy `NOT NULL table_code`); returned as 500, not disguised as 403 |
| 401 | `POST /api/orders` without a valid customer session (missing, unknown, revoked, QR rotated, umbrella inactive); one generic message for all of them. Checked before the cart is validated |
| 404 | order id not found (status update); `POST /api/public/customer-sessions` and `locations/resolve` with an unknown/revoked/oversized QR token or inactive umbrella; wrong tracking token |
| 409 | status transition not allowed |
| 415 | Content-Type is not JSON |
| 422 | well-formed order referencing a nonexistent or out-of-stock product (all offending ids listed) |

## Database and migrations
Tables `customer_orders`, `customer_order_items`, `venue_locations`, `location_qr_tokens`, `order_tracking_tokens` and `customer_sessions` (V5: location, QR token, token hash, timestamps; `customer_orders.customer_session_id` nullable, so legacy orders stay valid). Order items snapshot `product_name`, `unit_price` and `line_total` at order time. `table_code` is nullable. `product_id` is a plain reference (no FK) so deleting a menu item keeps order history.

Schema changes for the order tables are Flyway migrations in `src/main/resources/db/migration` (`V1` to `V5`; V5 is `V5__customer_sessions.sql`, additive and idempotent, with a manual rollback in its header comment). Flyway runs at application startup, before Hibernate. `ddl-auto: update` is still on for the menu tables, but it never relaxes an existing NOT NULL, which is why `table_code` needs V2.

| Database state at startup | What Flyway does |
|---|---|
| Empty | Not baselined. Runs V1 (creates the tables), then V2. |
| Created by Hibernate (existing Railway DB; `table_code NOT NULL`; no `flyway_schema_history`) | `baseline-on-migrate` baselines at version 0, then runs V1 (all `IF NOT EXISTS`, a no-op for existing tables and rows), then V2 (`DROP NOT NULL`). Tables are never dropped or recreated, and rows are kept. |
| Already migrated | "Schema is up to date. No migration necessary." |

Settings are in `application.yml` (`spring.flyway.*`). Baseline version 0 (not 1) is deliberate: it makes sure V1 and V2 are not skipped on a database that already has tables. If a migration fails, the application fails to start. On Railway a failed deploy leaves the previous deployment running; it does not silently run with a broken schema. The database user needs DDL rights (Hibernate `ddl-auto: update` already requires them).

Rules: never edit a released `V<n>` file (Flyway checks its checksum); add a new `V<n+1>` file instead. Keep migrations idempotent and non-destructive.

Verification status: the migration path is covered by `ExistingDatabaseMigrationTests` and `FreshDatabaseMigrationTests` (H2, PostgreSQL mode) and was run by hand against PostgreSQL 16 in Docker, both on a database created by the previous order code and on an empty one. V5 was additionally run by hand on an empty local PostgreSQL 16 (Docker): `Successfully applied 5 migrations ... now at version v5`. It has **not** been run against the Railway database; the first deploy that contains it is its first run there.
