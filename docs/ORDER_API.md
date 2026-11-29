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

## Database
Tables `customer_orders` and `customer_order_items`. The app uses `ddl-auto: update`, which creates them on startup; the equivalent reviewable SQL is `src/main/resources/db/migrations/V1__create_customer_orders.sql` (no migration tool exists in the repo, so it is not run automatically). `table_code` is nullable: `ddl-auto: update` does not drop an existing NOT NULL, so databases created earlier must run `V2__customer_orders_table_code_optional.sql` once (`ALTER TABLE customer_orders ALTER COLUMN table_code DROP NOT NULL`). Existing rows are untouched. The application also runs that same idempotent statement at startup (`OrderSchemaRepair`; disable with `app.schema.relax-table-code=false`), so a database created by the earlier order feature heals itself on the next deploy; if it cannot (e.g. insufficient privileges) it logs a warning naming the SQL file. `product_id` is a plain reference (no FK) so deleting a menu item keeps order history.
