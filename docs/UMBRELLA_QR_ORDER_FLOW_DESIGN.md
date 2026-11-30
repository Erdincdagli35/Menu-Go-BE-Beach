# Umbrella QR & Customer Order Flow — Design Proposal

Date: 2026-11-30
Base: `test` (review-only design; no runtime behavior changed)

## 1. Current-state findings

- Angular customer route is `/menu/beach`.
- The current order request contains language, note and product/quantity lines; it does not send a location identifier.
- The current backend order model accepts optional `tableCode`; it does not establish a verified umbrella identity.
- There is no customer-facing order-status tracking route in the current Angular route table.
- Therefore, printing QR codes today would only open the same menu. It would not yet associate an order with an umbrella or provide isolated order tracking.

## 2. Proposed customer experience

1. Guest scans the unique QR physically attached to an umbrella.
2. The QR opens the beach menu with an opaque public location token, e.g. `/menu/beach?spot=<opaque-token>`.
3. Backend resolves the token to an active location belonging to the correct venue. The UI may display a friendly label such as “Şemsiye 12”; the internal numeric database ID is never trusted from the browser.
4. Guest browses the menu and submits an order. The backend derives the location from the resolved QR context, validates products and prices, and persists the order-location relationship.
5. The API returns the order confirmation plus a separate high-entropy order-tracking capability. The guest can open a “Siparişlerim” view for that order and see only its status.
6. Staff see the location label in the operational order panel and can move the order through permitted states.

## 3. Proposed data model (subject to implementation review)

- `venue_locations`: id, venue_id, display_name, location_type, active, created_at, updated_at.
- `location_qr_tokens`: id, location_id, token_hash, status, created_at, revoked_at, rotated_at.
- `customer_orders`: add nullable `location_id` foreign key during migration; retain legacy `table_code` only for backward compatibility until old data is reconciled.
- `order_tracking_tokens`: id, order_id, token_hash, created_at, expires_at, revoked_at.

Token values are generated with a cryptographically secure random generator. Persist only a one-way hash of the raw token. Raw tokens are shown only at QR generation time and are not logged.

## 4. API proposal

- `GET /api/public/locations/resolve?token=...`: validate an active QR token and return only safe public location details (venue/menu context and display label).
- `POST /api/orders`: accept an opaque QR token or a server-issued short-lived location context; resolve location server-side. Never accept a client-supplied numeric location ID as proof.
- `GET /api/public/orders/{orderId}/status`: require a separate high-entropy tracking token (header preferred); return only that order's safe status/timestamps.
- Admin-only location endpoints: list/create/update/deactivate locations; rotate/revoke QR token; generate printable QR payloads. Enforce venue scoping and role authorization.

Exact endpoint shapes should be finalized with the existing API conventions before coding.

## 5. Security and abuse controls

- A static QR is a bearer credential: it can be photographed, copied, or shared. It identifies a location but does not prove that a person is physically at that umbrella.
- Use long random tokens (at least 128 bits of entropy), hash at rest, support immediate revocation/rotation, rate-limit resolution and order creation, and avoid token values in application logs/analytics.
- Do not expose the location token as authority to list every order at that location.
- Give each submitted order a separate unguessable tracking token. Scope it to one order, keep it read-only, and allow revocation/expiry.
- Any edit/cancel operation must be checked against the order state and a stronger short-lived customer capability; do not assume possession of a location QR authorizes changes to an existing order.
- Staff endpoints remain authenticated and role-scoped. Customer tokens must never grant staff access.
- Consider optional operational mitigations for copied QR codes (visible umbrella label confirmation, staff verification, anomaly/rate limits). GPS/IP checks are not reliable proof of physical presence and should not be the primary control.

## 6. Order and location lifecycle

- Location: `ACTIVE` / `INACTIVE`; QR token: `ACTIVE` / `REVOKED`.
- Order state and payment/adisyon state remain separate.
- An order can be `DELIVERED` while its bill remains `OPEN`; POS collection transitions the bill to `PAID`.
- The design must decide whether multiple guest orders at one umbrella share a single open bill or remain separate until staff consolidate them.
- A guest should see only the order(s) created in their own browser/session, not all orders at the umbrella.

## 7. QR test set

Do not print or distribute production QR codes from this design-only branch. Once the public menu URL and location-token API are implemented, generate a separate test set for at least:
- TEST-U01 — Şemsiye 01
- TEST-U02 — Şemsiye 02
- TEST-U03 — Şemsiye 03

Acceptance checks:
1. Each QR opens the menu and resolves to its own location label.
2. An order from U01 appears under U01 in staff view and not U02/U03.
3. U01's tracking credential cannot read U02's order or the umbrella-wide order list.
4. Revoked/unknown tokens cannot create orders.
5. A copied QR can be recognized as a bearer-token limitation; the UI/staff workflow does not claim it proves physical presence.
6. Customer order status updates without exposing staff-only details.
7. Legacy orders without a location continue to render safely.

## 8. Implementation sequence

1. Finalize location vocabulary and guest/bill behavior.
2. Backend migration, location/token services, validation and tests.
3. Customer QR resolution and location-aware order creation.
4. Order tracking capability and customer status UI.
5. Staff order panel location label and operational filters.
6. Admin QR management and printable test QR export.
7. Live end-to-end tests with three isolated test locations.

## 9. Open product decisions

- Are test locations named simply “Şemsiye 01–03”, or should the initial test set mirror actual umbrella numbers?
- Does each guest order create a separate bill, or should all orders at one umbrella accumulate into one open bill?
- Can a customer cancel only their own order, and until which state? Recommended initial rule: cancellation is allowed only before staff accept/start preparation.
- Should the tracking view be a separate page, or an order confirmation panel that can be reopened from the same browser? Recommended: dedicated `/order/:id` route with a tracking capability, while keeping the order confirmation screen.
- Do locations need other types later (table, sunbed, cabana), or is the first release strictly umbrellas?

## 10. Scope and safety

This PR is documentation only. It does not add migrations, endpoints, QR images, frontend routes, or change Railway configuration. No merge or deployment is performed.
