# Order API contract (for the Angular frontend)

Base path `/api/orders`. JSON only (`Content-Type: application/json`). Money is a decimal number with 2 decimals; currency is the menu's (no conversion).
Auth/CSRF/CORS follow `docs/ADMIN_AUTH_AND_CORS.md`: admin calls need `withCredentials: true` (JSESSIONID) and, for PUT, the `X-XSRF-TOKEN` header from `GET /api/auth/csrf`.

| Endpoint | Access |
|---|---|
| `POST /api/orders` | Public. CSRF-exempt (anonymous QR customers, no session needed); CORS origin allow-list still applies |
| `GET /api/orders` | ADMIN session (anonymous: 403) |
| `PUT /api/orders/{id}/status` | ADMIN session + CSRF header (otherwise 403) |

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

`201 Created`:
```json
{ "id": 41, "tableCode": null, "status": "NEW", "note": "No ice",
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
| 401/403 | `GET`/`PUT` without an ADMIN session, `PUT` without a CSRF token, or an `Origin` outside `APP_CORS_ALLOWED_ORIGINS` ("Invalid CORS request"). Never returned for `POST /api/orders` because of a server error |
| 500 | unexpected server/database failure (e.g. a legacy `NOT NULL table_code`); returned as 500, not disguised as 403 |
| 404 | order id not found (status update) |
| 409 | status transition not allowed |
| 415 | Content-Type is not JSON |
| 422 | well-formed order referencing a nonexistent or out-of-stock product (all offending ids listed) |

## Database and migrations
Tables `customer_orders` and `customer_order_items`. `table_code` is nullable. `product_id` is a plain reference (no FK) so deleting a menu item keeps order history.

Schema changes for the order tables are Flyway migrations in `src/main/resources/db/migration` (`V1__create_customer_orders.sql`, `V2__customer_orders_table_code_optional.sql`). Flyway runs at application startup, before Hibernate. `ddl-auto: update` is still on for the menu tables, but it never relaxes an existing NOT NULL, which is why `table_code` needs V2.

| Database state at startup | What Flyway does |
|---|---|
| Empty | Not baselined. Runs V1 (creates the tables), then V2. |
| Created by Hibernate (existing Railway DB; `table_code NOT NULL`; no `flyway_schema_history`) | `baseline-on-migrate` baselines at version 0, then runs V1 (all `IF NOT EXISTS`, a no-op for existing tables and rows), then V2 (`DROP NOT NULL`). Tables are never dropped or recreated, and rows are kept. |
| Already migrated | "Schema is up to date. No migration necessary." |

Settings are in `application.yml` (`spring.flyway.*`). Baseline version 0 (not 1) is deliberate: it makes sure V1 and V2 are not skipped on a database that already has tables. If a migration fails, the application fails to start. On Railway a failed deploy leaves the previous deployment running; it does not silently run with a broken schema. The database user needs DDL rights (Hibernate `ddl-auto: update` already requires them).

Rules: never edit a released `V<n>` file (Flyway checks its checksum); add a new `V<n+1>` file instead. Keep migrations idempotent and non-destructive.

Verification status: the migration path is covered by `ExistingDatabaseMigrationTests` and `FreshDatabaseMigrationTests` (H2, PostgreSQL mode) and was run by hand against PostgreSQL 16 in Docker, both on a database created by the previous order code and on an empty one. It has **not** been run against the Railway database; the first deploy of this change is its first run there. Check the deploy log for `Successfully applied 2 migrations ... now at version v2`.
