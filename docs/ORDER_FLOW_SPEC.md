# Order Flow — Product & Technical Specification

- **Project:** Teras Otel / Menu Go Beach
- **Document:** `docs/ORDER_FLOW_SPEC.md`
- **Date:** 2026-11-30
- **Status:** Product decisions consolidated; technical design proposed; implementation not authorized
- **Target branch:** `test`
- **Document branch:** `docs/order-flow-spec-20261130`
- **Scope:** Documentation only. No application code, database migration, API implementation, QR token generation, Railway configuration, or deployment is included.

> This specification consolidates the 52 Order Flow product decisions made by the Product Owner. It supersedes conflicting *proposals/open questions* in earlier design notes where the Product Owner has since made an explicit decision. It does not claim that proposed APIs or entities already exist.

## 1. Goals and non-goals

### 1.1 Goals

Build a reliable beach/hotel ordering workflow in which:

1. A customer scans the QR code assigned to an umbrella and is bound to that verified location.
2. Multiple independent customer devices can place orders under one open umbrella adisyon.
3. Each order preserves its own identity, lifecycle, audit history, and tracking capability.
4. Products route to their assigned preparation unit (initially kitchen/bar).
5. Staff can prepare, claim, partially deliver, and complete orders without losing item-level history.
6. Stock reservations, actual consumption, payments, refunds, and adisyon closure are separate, auditable financial/operational events.
7. Staff can intervene through role-based permissions.
8. Customers see shared umbrella order progress without seeing other customers' personal or payment information.
9. Reports and exports reconcile to authoritative order, payment, stock, and audit records.
10. Each delivery increment is a vertical slice: backend + frontend + tests + security review.

### 1.2 Non-goals for the first vertical slice

- POS terminal integration or automatic card collection/refunds.
- Accounting-provider or third-party API integration.
- Advanced forecasting, customer profiling, or product-profitability analytics.
- GPS-based proof that a customer is physically at an umbrella.
- Implementation of the full preparation, stock, payment, refund, notification, and reporting domains in Slice 1.
- Production branch changes or deployment.

## 2. Product decisions register (52/52)

The following register records the Product Owner's selected behavior. A selection is a product decision; technical details marked as open in §12 still require approval.

| # | Decision | Product rule |
|---|---|---|
| 01 | A | One open adisyon per umbrella. Independent orders retain their own IDs, timestamps, and histories; they are grouped under the umbrella adisyon. |
| 02 | B | Validate product active/available status, stock policy, price, and location before accepting an order. Automatic routing happens only after validation. |
| 03 | A | Main order becomes READY only when every preparation-unit work order is READY. |
| 04 | A | Customer may edit/cancel only before preparation starts. Once preparation starts, staff intervention is required. State transition must be atomic against races. |
| 05 | A | Staff manually records physical POS/cash collection. Order delivery and payment status remain separate. |
| 06 | A | Partial payments are supported. Adisyon balance is calculated from payment entries; no payment deletion, only reversal/refund entries. |
| 07 | A | Physical QR token and customer-session token are separate. QR tokens are revocable/rotatable. |
| 08 | A | Each customer/device has an independent session; orders from all sessions at the umbrella share the open adisyon. Closing the adisyon invalidates all its sessions. |
| 09 | B | Customers at the same umbrella can see all umbrella orders, subject to the privacy rules in #50. |
| 10 | B | Customer sessions remain valid until the adisyon closes. Absolute maximum lifetime/re-authentication is an unresolved security decision; see §12. |
| 11 | A | Staff can fully intervene in orders/adisyons (edit, add/remove lines, quantity, cancel, transfer). Preserve old work orders and create replacement/revised work where preparation has begun; audit every change. |
| 12 | C | Role-based access. Initial roles: manager, waiter, kitchen, bar. Exact permission matrix is pending the User Profiles module. |
| 13 | A | Each product is assigned to exactly one preparation unit; unit assignment is snapshotted on the order line/work order. Future units must be supported. |
| 14 | A | Preparation board uses New / Preparing / Ready columns, order number, umbrella, items, quantities, notes, and wait time. Unit staff operate only their own work. |
| 15 | A | Waiter claims an order when the main order is READY; waiter may release it; manager may reassign. Claim/release/delivery are audited. |
| 16 | A | Waiter confirms physical delivery; customer confirmation is not required. Record actor and time. |
| 17 | C | Escalation for ready-but-unclaimed/undelivered orders: waiter, then shift lead, then manager. No automatic cancellation or automatic order-state mutation. |
| 18 | C | Physical stock consumption occurs only when the waiter confirms delivery. Prevent duplicate consumption. |
| 19 | B | If stock becomes insufficient after order acceptance, suggest alternatives; never substitute automatically. Staff coordinates customer approval and preserves the original line/history. |
| 20 | C | When menu price changes after order, authorized staff may retain old price, apply new price, or enter a custom price. Snapshot and audit the change; inform customer and obtain approval when the payable price changes. |
| 21 | A | An umbrella cannot be assigned to a new group until the prior adisyon is fully closed. Closing invalidates old sessions. |
| 22 | A | Automatically close an adisyon when all orders are delivered or validly cancelled, no preparation/delivery work remains, balance is zero, and no payment is pending. |
| 23 | C | Support structured standard special-request options and free text at item and order level. Route relevant notes only to the responsible unit; audit edits. |
| 24 | C | Support configurable option groups, required/optional selections, min/max choices, free/paid extras, and order-time snapshots of selections/prices. |
| 25 | A | Product-specific maximum order quantity, configured by manager and enforced by backend. Later limit changes do not alter existing orders. |
| 26 | A | A product belongs to exactly one preparation unit. Different preparation units remain separate lines/work orders. |
| 27 | A | FIFO per preparation unit. Server timestamp plus unique sequence resolves ties. No manual priority bump; pauses require reason/time. |
| 28 | D | Product-level initial preparation estimates plus actual start/end timestamps; historical performance may improve estimates when enough data exists. Estimates are informational. |
| 29 | C | Customer sees overall and item-level statuses, with timestamps, within the shared umbrella view. |
| 30 | D | Live QR order tracking plus optional Web Push. No phone number required; notifications are opt-in and adisyon closure invalidates subscriptions. |
| 31 | C | Offline queue and safe retry using a unique idempotencyKey. Duplicate same-payload requests return the original result; same key with different payload is rejected. Closed session/adisyon queued requests are not silently accepted. |
| 32 | A | Append-only audit log for actor/session, time, operation, entity, old/new values, reason where applicable, and source. |
| 33 | A | Customer may cancel individual items before preparation starts. After preparation starts, staff intervention is required. Preserve work-order history and recalculate adisyon balance. |
| 34 | B | Staff can group/merge orders for operations. Preserve source order IDs/history and use a relation/group model, not destructive rewriting. |
| 35 | A | Waiter/manager may transfer order/adisyon to another umbrella. Preserve history; target must not already have an open adisyon. |
| 36 | D | QR + session + risk controls: validate QR, active umbrella/open adisyon, rate/anomaly controls, revocation/rotation, and security-event logging. GPS is not required. |
| 37 | C | Product-specific sale start/end times. Backend enforces local business timezone; existing orders are unaffected by schedule changes. |
| 38 | C | Product may be closed manually or automatically when stock reaches zero. Stock returning does not automatically reopen a product; authorized staff must reopen it. |
| 39 | C | Financial + operational reporting: orders, products, payments, adisyon, stock consumption, prep performance, cancellations, and staff activity. |
| 40 | C | Export CSV, XLSX, and PDF; no external API integration in the initial scope. |
| 41 | C | Customer orders require a valid QR/session. Authorized staff may create orders manually against a selected umbrella. |
| 42 | C | Sale requires all applicable schedules to be open: business, preparation unit, and product. Local timezone and overnight ranges are supported. |
| 43 | C | Stock is not reserved at order acceptance. Reservation occurs when preparation starts; delivery converts reservation to actual consumption. |
| 44 | B | Staff may partially deliver ready items while other items continue. Main order completes only when every item is delivered or validly cancelled. |
| 45 | C | Role-based refunds/payment corrections: manager full authority; authorized staff within configured limits. Preserve reversals and audit. |
| 46 | D | Order groups can be merged and split later. Preserve original orders, IDs, and all operational/financial history. |
| 47 | C | Transfer before preparation may be done by authorized staff; transfer after preparation starts or items are ready requires manager approval. |
| 48 | B | Merge identical lines only when product, options, extras, notes, and pricing attributes match. Different configurations remain separate. |
| 49 | D | Device-based session continuity plus security controls, renewal/rate/anomaly checks, and session-count controls. |
| 50 | B | Shared umbrella view shows order details/status but hides names, phone, session/tracking tokens, payment details, and internal staff notes. |
| 51 | D | Advanced notification center: role/unit routing, escalation, sound, optional Web Push, history, retry, mute controls, and configurable thresholds. |
| 52 | D | Deliver vertical feature slices, each completed across backend, frontend, QA, and security before the next slice. |

## 3. Domain model proposal

Names below are conceptual. During implementation, map them to the existing JPA entities and avoid duplicate tables where a current entity already serves the same purpose.

### 3.1 Core entities

- **Venue / Business:** tenant or operating business boundary. Every location, product, order, and staff permission must be scoped to the correct venue.
- **VenueLocation:** umbrella/table/sunbed/cabana identity, display name, type, active flag, and venue relationship.
- **LocationQrToken:** hashed opaque token, location, status, creation/rotation/revocation timestamps. Raw token is shown only once.
- **CustomerSession:** independent customer device session, linked to location and current open adisyon; token hash, created/last-seen/revoked timestamps, device/session metadata with privacy minimization.
- **Adisyon:** one open bill per umbrella, status, opening/closing metadata, balance derived from payment ledger, and version for optimistic concurrency.
- **CustomerOrder:** unique order ID, adisyon, location snapshot/reference, source (CUSTOMER_QR or STAFF_PANEL), actor/session, timestamps, overall status, idempotency key.
- **OrderLine:** product reference plus order-time snapshots (name, price, quantity, unit, options, extras, note, prep unit, sale constraints as applicable), line lifecycle and delivery quantities/status.
- **OrderGroup / OrderGroupMembership:** non-destructive grouping and splitting of source orders.
- **WorkOrder / WorkOrderLine:** preparation-unit work queue; FIFO sequence; state, assigned unit, start/ready timestamps, pause metadata.
- **PaymentEntry:** immutable payment ledger entries; payment method, amount, actor, timestamp, source/reference, reversal relationship.
- **StockReservation / StockMovement:** reservation lifecycle and actual stock movement; linked to order line and idempotent delivery event.
- **AuditEvent:** append-only business audit record.
- **Notification / NotificationDelivery:** event, recipient role/user/device, channel, attempt/delivery/read state.
- **ProductAvailabilityWindow / BusinessHours / UnitHours:** time-window rules, timezone, manual availability override and reason.

### 3.2 Important database invariants

1. At most one OPEN adisyon per location. Prefer a PostgreSQL partial unique index on `location_id` for OPEN rows, plus transactional conflict handling. A service-level “check then insert” alone is insufficient.
2. A customer order must reference exactly one valid adisyon and location.
3. A customer QR order must be authorized by a valid QR-resolved location and active customer session; client-supplied numeric location IDs are never proof.
4. A staff-created order must have an authenticated actor and an authorized location/role.
5. Raw QR, customer-session, and order-tracking tokens are never stored in plaintext or written to logs. Store cryptographic hashes and compare safely.
6. A tracking capability is scoped to one order. It must not authorize umbrella-wide listing.
7. Idempotency keys are unique in their defined scope. Reuse with a different canonical request payload returns a conflict.
8. Order, line, work-order, payment, reservation, movement, and audit histories are not destructively overwritten.
9. Delivery confirmation and stock consumption must be one transaction or a recoverable idempotent workflow; duplicate delivery requests cannot consume stock twice.
10. Price, product name, unit, option, extra, and prep-unit snapshots preserve what was accepted at order time.
11. All monetary calculations use decimal/fixed precision, never binary floating-point.
12. All business schedule calculations use the venue's configured IANA timezone; store instants in UTC and preserve the timezone identifier for interpretation.

## 4. State and lifecycle proposal

These are proposed explicit states; the final enum names must be aligned with existing code before implementation.

### 4.1 Location and tokens

- Location: `ACTIVE`, `INACTIVE`.
- QR token: `ACTIVE`, `REVOKED`, `EXPIRED` (if expiry is adopted).
- Customer session: `ACTIVE`, `REVOKED`, `EXPIRED`, `ADISIYON_CLOSED`.

### 4.2 Adisyon

- `OPEN` → `CLOSED`.
- Close is a guarded, atomic domain operation, not a UI-only status update.
- Close conditions: all orders delivered or validly cancelled; no open work/preparation/delivery task; computed outstanding balance equals zero; no pending payment/refund action; all linked reservations resolved.
- On close, revoke every customer session and Web Push subscription associated with that adisyon.
- New customer group cannot take over the umbrella until close commits.

### 4.3 Main order, work order, and item delivery

The product decisions require separate aggregate and item-level state. Do not force all semantics into one enum.

- Work order: `NEW` → `PREPARING` → `READY`; controlled pause/resume and cancellation transitions are audited.
- Main order: `NEW`, `PREPARING`, `READY`, `PARTIALLY_DELIVERED`, `DELIVERED`, `CANCELLED` (proposed).
- Main order reaches `READY` only when all required work orders are READY.
- A ready item may be delivered before all work orders are READY. In that case the aggregate should expose a partial-delivery condition without falsely marking the entire order READY or DELIVERED.
- Main order reaches `DELIVERED` only when all non-cancelled quantities are delivered.
- Each line/quantity tracks preparation and delivery independently.
- Q3's “all work units ready before main READY” and Q44's “allow early partial delivery” are both preserved by separate aggregate and line/work-order state. The exact transition table needs approval in §12.

### 4.4 Payment and stock

- Order lifecycle is independent from payment lifecycle.
- Payment ledger is append-only. Corrections are reversal/refund entries, never delete/update-in-place.
- Reservation lifecycle: `RESERVED` at preparation start → `CONSUMED` at delivery; release when cancellation/void is valid; `WASTE` records physical loss where applicable.
- Reservation is not physical consumption. Delivery confirmation is the consumption event.
- A product can become unavailable due to manual closure or stock reaching zero. A stock-restock event does not override a manual closure; authorized staff explicitly reopens it.

## 5. Security, privacy, concurrency, and reliability

### 5.1 QR and customer-session security

- QR tokens are bearer capabilities identifying a location, not proof of physical presence.
- Generate at least 128 bits of cryptographically secure entropy; hash at rest; support immediate rotation/revocation.
- QR resolution reveals only safe public location/menu context.
- Customer session token is separate from QR and order tracking tokens.
- Same device may resume its active session; a new device creates its own session.
- Session renewal, per-location/per-device session counts, rate limits, anomaly detection, and revocation must be enforced server-side.
- Adisyon closure revokes every linked session.
- Absolute session lifetime remains an explicit security decision; do not silently add or omit it.
- Prefer secure, HttpOnly, Secure, appropriately SameSite-configured cookies where cross-origin deployment permits; finalize cookie/CSRF details with the current CORS and CSRF architecture.
- Never expose session/tracking tokens in URLs, logs, analytics, shared order views, or screenshots.

### 5.2 Shared umbrella customer view

Allowed:
- Order number/label, product and quantity, created time, item-level progress, safe status timestamps.

Not allowed:
- Name, phone, email, customer/device/session identifiers, QR/session/tracking token, payment method/amount, internal staff notes, staff identity, or private audit details.

Free-text notes are untrusted. They must not be copied into the shared view by default. If customer-visible notes are ever needed, introduce a separate explicitly public field rather than attempting unreliable PII redaction from internal notes.

### 5.3 Authorization

- Enforce authorization in backend services/controllers, not only by hiding frontend controls.
- Initial roles are manager, waiter, kitchen, bar; exact matrix is pending User Profiles.
- Kitchen/bar can access only their own unit's work orders.
- Waiter can claim/release/deliver within assigned operational scope.
- Manager can reassign, approve restricted transfers, and perform manager-only financial actions.
- Customer capabilities never grant staff/admin access.
- Staff manual order creation and transfer must record authenticated actor and source.

### 5.4 Concurrency and idempotency

- Use DB constraints/transactions/locking for open-adisyon creation, order submission, line edits vs prep start, payment recording, refund, stock reservation, delivery, transfer, and close.
- Compare-and-set/version checks prevent two actors from successfully applying conflicting transitions.
- Idempotency key is required for retryable customer order submission and delivery/stock-consumption operations.
- Same idempotency key + same canonical payload returns the original response; same key + different payload returns a conflict.
- A queued offline request must be revalidated against current session, adisyon, product availability, price policy, and order limits when it reaches the server. If the adisyon/session is closed, reject visibly; never silently attach it to a new adisyon.
- Notifications and event consumers must be idempotent to avoid duplicate alerts.

### 5.5 Audit

Append-only audit events should include:
- actor type and actor/session ID (minimized for customer privacy),
- source (CUSTOMER_QR, STAFF_PANEL, KITCHEN, BAR, WAITER, MANAGER, SYSTEM),
- action and entity identifiers,
- server timestamp,
- old/new values or a safe structured diff,
- reason where required,
- correlation/request/idempotency identifier.

Audit data is not editable through normal application flows. Access is restricted and audit reads should themselves be auditable where appropriate.

## 6. API scope and proposed contract

All paths and payloads in this section are **proposals** to be reconciled with existing controllers/DTOs before implementation. They are not claims that these endpoints currently exist. Preserve existing conventions where safe; avoid duplicate endpoints that perform the same operation.

### 6.1 Existing endpoints identified in the current project context

Backend routes previously inspected:
- `GET /api/public/locations/resolve?token=...`
- `GET /api/admin/locations`
- `POST /api/admin/locations`
- `POST /api/admin/locations/{id}/qr-token`
- `DELETE /api/admin/locations/{id}`
- `POST /api/orders`
- `GET /api/orders/public/{id}/status` (requires `X-Order-Tracking-Token`)
- `GET /api/orders`
- `PUT /api/orders/{id}/status`

Existing order creation currently accepts optional location token according to the inspected project notes. Slice 1 must make verified location/session mandatory for customer QR submissions while preserving a distinct authenticated staff path. Existing location/order APIs should be re-read from the target `test` branch before code changes.

### 6.2 Slice 1 API proposal

| Method | Proposed path | Access | Purpose |
|---|---|---|---|
| GET | `/api/public/locations/resolve?token={qrToken}` | Public, rate-limited | Resolve active QR to safe location/menu context. |
| POST | `/api/public/customer-sessions` | Public + valid QR context | Create or resume device session; return safe session state. |
| GET | `/api/public/customer-sessions/current` | Active customer session | Return current location/adisyon context. |
| POST | `/api/orders` | Active customer session + valid QR binding | Create customer order; require `Idempotency-Key` or body `idempotencyKey`; never trust client location ID. |
| GET | `/api/orders/public/{orderId}/status` | Order-specific tracking capability | Read safe status for one order only. Preserve existing header contract if already implemented. |
| GET | `/api/public/adisyons/current/orders` | Active session linked to open adisyon | Shared umbrella order view, privacy-filtered. |
| POST | `/api/admin/orders` | Authenticated staff with permission | Create a staff-originated order for an explicitly selected active umbrella. |
| GET | `/api/admin/locations` | Authenticated authorized staff | List locations in venue scope. |
| POST | `/api/admin/locations` | Manager/authorized admin | Create location. |
| POST | `/api/admin/locations/{id}/qr-token` | Manager/authorized admin | Rotate/reissue QR token; return raw token once. |
| GET | `/api/admin/adisyons/open` | Authorized staff | List open adisyons and location labels. |
| GET | `/api/admin/orders` | Authorized staff | Operational order list with location/adisyon context. |

The exact session cookie/header transport, request DTOs, and whether customer-session creation is a separate route or folded into QR resolution are open implementation choices. Keep token roles distinct even if endpoint count is reduced.

### 6.3 Proposed request/response shapes

Customer session creation (illustrative):
```json
{
  "qrToken": "<opaque-qr-token>",
  "deviceSessionId": "<client-generated-random-id>"
}
```

Customer order submission (illustrative):
```json
{
  "lang": "tr",
  "note": "Genel sipariş notu",
  "items": [
    {
      "productId": 123,
      "quantity": 2,
      "options": [],
      "extras": [],
      "note": "Bir tanesi şekersiz"
    }
  ],
  "idempotencyKey": "<unique-random-key>"
}
```

The customer request must not be authoritative for location, unit price, prep unit, stock, adisyon ID, actor role, or final line totals. The backend derives or snapshots these from trusted server-side records and the authenticated session.

Staff order creation (illustrative):
```json
{
  "locationId": 12,
  "lang": "tr",
  "note": "Personel tarafından alınan sipariş",
  "items": [
    { "productId": 123, "quantity": 1, "options": [], "extras": [], "note": null }
  ],
  "idempotencyKey": "<unique-random-key>"
}
```

### 6.4 Standard response and error behavior

- Use existing API response conventions; do not introduce a second envelope without reason.
- Return server-generated order ID, adisyon-safe reference, accepted line snapshots, and a separate order-tracking capability (raw capability returned once only).
- Invalid/rotated QR: `404` or existing safe not-found response; do not reveal token validity details beyond what the UI needs.
- Inactive location or closed adisyon: conflict/validation response; no order creation.
- Missing/invalid customer session: `401`/safe authorization response.
- Customer request with forged location/adisyon/price fields: reject or ignore untrusted fields; never honor them.
- Idempotency conflict (same key, different payload): `409`.
- Product unavailable, schedule closed, quantity limit exceeded, or invalid option: stable field-level validation response.
- Rate limit: `429` with retry guidance where safe.
- Never return internal stack traces, secrets, token hashes, staff-only notes, or payment data to customer endpoints.

## 7. Slice 1 — QR, customer session, adisyon, and basic order

### 7.1 Slice 1 objective

Deliver one end-to-end vertical path:

**Scan valid umbrella QR → resolve location → create/resume independent device session → obtain/create the one open adisyon → submit order idempotently → see the order in the shared umbrella view and staff panel.**

Slice 1 establishes the foundational identities and relationships. It does not attempt to complete preparation, payment, stock, refunds, or reporting.

### 7.2 In scope

- Verify/align location and QR token behavior with the existing implementation.
- QR resolution and safe location label.
- Separate customer session identity and device continuity.
- Open-adisyon creation/reuse with concurrency protection.
- Customer order creation bound to session + location + adisyon.
- Authenticated staff-created order path.
- Order tracking capability scoped to one order.
- Shared umbrella order view with privacy filtering.
- Idempotent order submission and safe retry behavior.
- Minimal staff order list showing umbrella/adisyon context.
- Audit events for session creation/reuse, order creation, and staff-originated order creation.
- Unit, integration, authorization, concurrency, and frontend tests.

### 7.3 Out of scope for Slice 1

- Kitchen/bar work-order board and FIFO execution.
- Partial delivery, waiter claim/release, escalation and push notifications.
- Stock reservation, consumption, waste, and alternative-product workflow.
- Payment ledger, partial payment, refunds, and automatic adisyon close.
- Order merge/split and umbrella transfer.
- Full product option/extra editor and dynamic sale schedules (unless existing product data already supports a required minimal snapshot; full behavior belongs in later slices).
- CSV/XLSX/PDF reporting.
- Advanced analytics.
- POS integration.
- Production deployment.

### 7.4 Backend task breakdown

| ID | Task | Expected result |
|---|---|---|
| BE-01 | Re-read current `test` branch controllers, DTOs, entities, migrations, security config, and tests | Implementation map and compatibility notes; no duplicate model/API. |
| BE-02 | Finalize Slice 1 domain mapping | Map existing Location/Order/token classes; add only missing concepts. |
| BE-03 | Customer session service | Opaque session token, hashed at rest, location/adisyon binding, device continuity, revoke support. |
| BE-04 | QR resolution enforcement | Only active, unrevoked QR tokens resolve; safe response; rate limits/security logging. |
| BE-05 | Open adisyon service + DB invariant | Exactly one open adisyon per umbrella under concurrent requests. |
| BE-06 | Customer order authorization | Customer order requires valid QR-bound active session and server-derived location/adisyon. |
| BE-07 | Staff order creation | Separate authenticated staff path; source and actor recorded; role check delegated to current permission model. |
| BE-08 | Idempotency | Same key/payload returns original order; same key/different payload conflicts. |
| BE-09 | Order tracking capability | Separate high-entropy token, hash at rest, read-only scope to one order. |
| BE-10 | Shared adisyon order read model | Only safe order/item/status fields; no personal, token, payment, or internal staff data. |
| BE-11 | Audit events | Record customer/staff source and relevant lifecycle actions without token leakage. |
| BE-12 | API documentation and error contract | DTO examples, status codes, validation errors, authorization matrix references. |

### 7.5 Frontend task breakdown

| ID | Task | Expected result |
|---|---|---|
| FE-01 | QR entry/resolution state | Resolve `spot` token and show the correct umbrella label; invalid/disabled QR has a clear error state. |
| FE-02 | Session continuity | Create/resume the same device session safely; no session token in URL or logs. |
| FE-03 | Session/adisyon context | Display active umbrella and order context; handle expired/revoked/closed context visibly. |
| FE-04 | Customer order submit | Send only product intent; include idempotency key; display server-confirmed result. |
| FE-05 | Safe retry/offline queue | Retry with same idempotency key; show pending until server confirmation; show explicit rejection if session/adisyon closed. |
| FE-06 | Shared umbrella order view | Show all umbrella orders with item/status detail; hide personal, payment, token, and internal fields. |
| FE-07 | Single-order tracking | Reopen status for one order using its separate tracking capability. |
| FE-08 | Staff panel integration | Show location/adisyon context and a staff-originated order path only when authorized. |
| FE-09 | Responsive/accessibility states | Verify phone/tablet/desktop layouts, loading, empty, error, and retry states. |

### 7.6 QA and security task breakdown

| ID | Task | Expected result |
|---|---|---|
| QA-01 | QR token tests | Valid, invalid, revoked, rotated, inactive-location cases. |
| QA-02 | Session tests | Same device resumes; new device creates independent session; wrong location/session rejected. |
| QA-03 | Adisyon concurrency test | Parallel first orders for one umbrella result in exactly one open adisyon. |
| QA-04 | Order idempotency tests | Duplicate same request creates one order; changed payload under same key returns conflict. |
| QA-05 | Cross-umbrella isolation | U01 session cannot create/read U02 order or adisyon. |
| QA-06 | Shared-view privacy tests | No name, phone, tokens, payment data, staff-only notes, or internal IDs exposed. |
| QA-07 | Staff authorization tests | Anonymous/customer cannot use staff order endpoint; unauthorized role denied. |
| QA-08 | Order tracking tests | Token reads only its order; missing/wrong/revoked token denied. |
| QA-09 | Error and validation tests | Invalid product, quantity, disabled product/location, malformed payload, rate limit. |
| QA-10 | Frontend E2E | U01/U02/U03 QR journeys, reload, retry, session continuation, order visibility. |
| SEC-01 | Token handling review | Entropy, hashing, one-time raw token display, log redaction, rotation/revocation. |
| SEC-02 | CORS/CSRF/cookie review | Cross-origin customer and staff paths follow the existing security architecture; no broad wildcard origins. |
| SEC-03 | Abuse controls | Rate limits and anomaly logging on QR resolution, session creation, and order submission. |
| SEC-04 | Data access review | Every query is venue/location/adisyon scoped; no IDOR across umbrellas. |

## 8. Slice 1 acceptance criteria

Slice 1 is complete only when all applicable criteria pass in CI and the test environment (without deploying to the live environment):

### QR and session

- [ ] Each active test QR resolves to exactly its own location label.
- [ ] Unknown, revoked, rotated-old, or inactive-location QR tokens cannot create a customer order.
- [ ] A valid QR does not itself grant access to existing orders; a separate active customer session is required.
- [ ] Same device with a valid session resumes that session; a second device gets a separate session.
- [ ] Session token is never exposed in query strings, application logs, analytics, or public responses.
- [ ] Location token, customer session token, and order tracking token are distinct capabilities.

### Adisyon and order creation

- [ ] Parallel first orders for one umbrella create/reuse exactly one open adisyon.
- [ ] Different umbrellas have independent open adisyons.
- [ ] Customer order is rejected if location/session binding is missing, invalid, revoked, or mismatched.
- [ ] Customer cannot choose a different location/adisyon by sending a forged ID.
- [ ] Staff order creation requires authentication and explicit location selection; actor/source are recorded.
- [ ] Same idempotency key and same payload create only one order and return the original result.
- [ ] Same idempotency key with a different payload returns a conflict and does not create a second order.
- [ ] Order lines preserve server-derived product/price snapshots needed to reproduce what was accepted.
- [ ] Each order has its own stable ID and tracking capability.

### Visibility and privacy

- [ ] A session at one umbrella can see all orders for that umbrella as selected in product decision #09.
- [ ] It cannot see orders from another umbrella.
- [ ] Shared view omits names, phones, emails, device/session identifiers, QR/session/tracking tokens, payment data, staff identity, internal notes, and audit details.
- [ ] An order tracking token can read only its associated order and cannot list the adisyon.

### Quality and operations

- [ ] Backend unit/integration/security tests pass.
- [ ] Frontend lint/build/unit tests pass.
- [ ] E2E tests cover at least three isolated test umbrellas.
- [ ] No secrets, active QR tokens, customer tokens, or test credentials are committed.
- [ ] API documentation matches implemented behavior.
- [ ] CI evidence is attached to the PR; no claim of live E2E unless it was actually run.
- [ ] No production branch, production deployment, or Railway configuration is changed.

## 9. Later vertical slices

### Slice 2 — Preparation and delivery

- Preparation-unit routing and snapshot.
- FIFO queue and preparation board.
- Work-order lifecycle and preparation time capture.
- Waiter claim/release/reassignment.
- Item-level and partial delivery; aggregate state transition table.
- Delivery confirmation and exactly-once delivery event.
- Delay escalation rules and staff notifications (initial in-app delivery).

### Slice 3 — Product availability and stock

- Product/unit/business schedule evaluation.
- Manual and stock-triggered product closure with independent reasons.
- Preparation-start stock reservation.
- Delivery converts reservation to consumption.
- Cancellation releases reservation or records waste.
- Alternative-product suggestion and customer approval.
- Concurrency/oversell handling and inventory reconciliation.

### Slice 4 — Adisyon, payments, transfers, and corrections

- Payment ledger and partial payments.
- Manual payment recording and balance calculation.
- Refund/reversal and role-based limits.
- Automatic adisyon close with all guards.
- Close invalidates all sessions and subscriptions.
- Order grouping merge/split.
- Umbrella transfer with target-open-adisyon check and manager approval rules.
- Price change approval and audit.
- Staff intervention and replacement work-order history.

### Slice 5 — Notifications and reporting

- Role/unit notification routing.
- Escalation thresholds and configurable timers.
- Notification center, sound, optional Web Push, mute, retry, read/delivery state.
- Financial and operational reports.
- CSV, XLSX, PDF export and filter controls.
- Reconciliation tests against source ledgers.

### Slice 6 — Full security and end-to-end hardening

- Full role/permission matrix from User Profiles.
- Session lifetime, renewal, abuse and revocation hardening.
- Cross-tenant and cross-location authorization testing.
- Concurrent order/payment/stock/transfer/close stress tests.
- Audit immutability/access review.
- Browser/device matrix and accessibility.
- Operational monitoring, backup/restore and incident runbooks.

## 10. Proposed event and audit vocabulary

Use domain events or equivalent transactional outbox records. Exact implementation (outbox table, queue, or current messaging mechanism) is not yet selected.

Examples:
- `LocationQrResolved`
- `CustomerSessionCreated`, `CustomerSessionResumed`, `CustomerSessionRevoked`
- `AdisyonOpened`, `AdisyonClosed`
- `OrderCreated`, `OrderLineChanged`, `OrderCancelled`
- `WorkOrderStarted`, `WorkOrderReady`, `OrderPartiallyDelivered`, `OrderDelivered`
- `StockReserved`, `StockReservationReleased`, `StockConsumed`, `StockWasteRecorded`
- `PaymentRecorded`, `PaymentReversed`, `RefundRecorded`
- `OrderGroupMerged`, `OrderGroupSplit`, `OrderTransferred`
- `ProductAvailabilityChanged`
- `NotificationQueued`, `NotificationDelivered`, `NotificationFailed`

Events that cause irreversible business effects must be idempotent and transactionally tied to their source operation. Do not introduce asynchronous messaging infrastructure solely because it appears in this list; first inspect the current project architecture and choose the simplest reliable mechanism.

## 11. Implementation and repository workflow

- All work must start from the latest `test` branch.
- Use feature/documentation branches based on `test`; PR base must be `test`.
- Do not inspect, modify, merge into, or deploy to `production` unless the Product Owner explicitly changes the standing boundary.
- Railway currently has a single environment named `production` whose service source branches have previously been reported as `test`. A push/merge to `test` may therefore trigger deployment into that Railway environment. Do not push/merge code or initiate deployment without explicit approval and a clear explanation of this environment mapping.
- Documentation-only commits do not change runtime behavior, but still require PR review.
- Keep this specification and the earlier QR design note aligned. Where they conflict, this Product Owner-approved specification governs.
- Each slice gets its own PR(s), test evidence, security notes, and acceptance checklist.
- No PR is merged without Product Owner approval.
- Do not describe a PR as deployed merely because it was created or merged.

## 12. Open decisions required before implementation

These items are intentionally not silently decided by this document.

| ID | Open question | Why it matters | Proposed resolution to review |
|---|---|---|---|
| OD-01 | Absolute maximum customer-session lifetime | Product choice #10 says session lasts until adisyon close; security needs a maximum exposure window. | Decide whether an absolute TTL can coexist with adisyon-close invalidation, and what happens to a still-open adisyon when it expires. |
| OD-02 | Exact role/permission matrix and refund limits | Choice #12/#45 requires role-based access and staff limits. | Define per-action permissions, monetary thresholds, and manager approval paths in User Profiles. |
| OD-03 | Aggregate order state transition table | Choice #03 says main READY only when all work units are ready; #44 allows earlier partial delivery. | Approve a formal state table with item/work-order states and aggregate PARTIALLY_DELIVERED semantics. |
| OD-04 | Stock reservation when stock is insufficient at preparation start | Choice #43 intentionally delays reservation until prep starts. | Decide whether a multi-ingredient recipe reserves all required components atomically; define alternative/customer approval and timeout behavior. |
| OD-05 | Reservation release vs waste | Choice #43/#18 differentiates reservation and consumption; #33 permits cancellation after prep only with staff intervention. | Define who decides release versus WASTE, whether partial quantities can be consumed, and how waste is costed. |
| OD-06 | Price change approval UX | Choice #20 permits old/new/custom price with customer notification/approval. | Define whether customer approval blocks preparation, how approval is captured, and what happens on rejection/no response. |
| OD-07 | Merge/split eligibility | Choice #34/#46 permits grouping and splitting while preserving payments and work history. | Define allowed order states and whether split is blocked after payment, reservation, preparation, or partial delivery. |
| OD-08 | Transfer of a partially prepared/partially delivered order | Choice #35/#47 allows transfer with manager approval after preparation starts. | Define whether existing work orders remain at source location or are re-routed; define how delivered lines and customer sessions move. |
| OD-09 | Session creation transport and CSRF strategy | Existing admin session/CORS/CSRF architecture is documented; public customer session is a new capability. | Review cookie vs header transport, origin policy, CSRF protection, and browser behavior before coding. |
| OD-10 | Idempotency scope and retention | Choice #31 requires safe retries. | Define key scope (session + endpoint or venue + endpoint), payload canonicalization, retention window, and conflict response. |
| OD-11 | Adisyon auto-close and refund edge cases | Choice #22 requires zero balance and no pending work; #45 adds refunds/reversals. | Define whether a refund can occur after close and whether such an action reopens or creates an adjustment record without reopening. |
| OD-12 | Schedule precedence and emergency override | Choice #37/#42 defines product, unit, and business schedules; #38 adds manual closure. | Define precedence (business closed > unit closed > product schedule > manual availability/stock block) and who may override each rule. |
| OD-13 | FIFO tie-breaking and pause semantics | Choice #27 specifies server timestamp + unique sequence, with pause reason/time. | Define whether paused work retains queue position or rejoins at the tail. |
| OD-14 | Notification threshold values and channels | Choice #17/#51 defines escalation and configurable thresholds, not exact times. | Configure per venue/unit defaults, quiet hours, retries, and who may mute which alerts. |
| OD-15 | Audit retention and access | Choice #32 requires append-only audit. | Define retention, export, privacy/legal requirements, and who can read sensitive audit data. |
| OD-16 | Tenant/venue scope and staff identity source | Current admin documentation describes one in-memory ADMIN account; product design expects multiple roles. | Align Order Flow with the User Profiles/venue membership model before staff endpoints are implemented. |
| OD-17 | Legacy order compatibility | Current order/location model has legacy fields and nullable location migration history. | Define migration/backfill policy and how unlocated historical orders appear in reporting. |
| OD-18 | Exact API route/DTO compatibility | Existing endpoint paths were identified, but full target-branch source must be re-read at implementation start. | Reconcile proposed routes in §6 with current controllers and avoid breaking existing test clients. |

## 13. Slice 1 definition of ready

Slice 1 may enter implementation only after:
1. OD-01 (session lifetime) is decided or explicitly accepted as a documented security risk for the first test-only iteration.
2. OD-02's minimum staff permission rules for staff order creation are agreed.
3. OD-09's customer session transport/CSRF design is approved.
4. OD-10's idempotency scope/retention is approved.
5. Current backend and frontend source are re-read from `test`, and the proposed API is reconciled to the actual code.
6. The Product Owner approves this specification and Slice 1 acceptance criteria.

**Current state:** Product decisions are consolidated; Slice 1 is planned; implementation has not started and is not authorized by this document.

## Appendix A — Existing project security context to revalidate

Earlier project documentation records:
- Session-based admin authentication using `JSESSIONID`.
- CSRF endpoint and explicit `X-XSRF-TOKEN` handling for state-changing authenticated requests.
- Credentialed cross-origin frontend requests and explicit CORS allow-list.
- Public anonymous order creation was previously CSRF-exempt; Slice 1 must revisit this when introducing customer sessions.
- Admin account was documented as a single in-memory ADMIN configured by environment variables; this is not sufficient as the final multi-role model.
- A 30-minute idle timeout was documented; an absolute maximum lifetime and login rate limiting were not documented as implemented.

These are historical repository notes, not a fresh live security audit. Re-verify actual code/config before relying on them.

## Appendix B — Explicitly excluded from this documentation change

- No source-code edits.
- No database migrations or schema changes.
- No API/controller/service implementation.
- No frontend implementation.
- No test execution claim.
- No QR generation or exposure of active QR tokens.
- No merge.
- No Railway configuration change or deployment.
