# Teras Otel / Menu Go Beach — Beta MVP Scope

- Date: 2026-12-03
- Status: Proposed Beta delivery baseline
- Base branch: `test`
- Scope: product and delivery scope only; this document does not implement application behavior.
- Parent references:
  - `docs/ORDER_FLOW_SPEC.md`
  - `docs/ORDER_FLOW_STATE_MACHINE.md`
  - `docs/ORDER_NOTIFICATION_SPEC.md`
  - `docs/UMBRELLA_QR_ORDER_FLOW_DESIGN.md`

## 1. Beta objective

Ship a limited, operationally useful beta that lets a guest scan the QR code assigned to a location, place an order, and have that order reach the correct preparation team. Staff must be able to see and progress the order using their assigned role.

Beta success is measured by four outcomes:

1. Orders are accepted once, associated with the correct QR location, and routed to the correct preparation unit.
2. The relevant staff can reliably see new orders and important status changes.
3. QR codes and customer sessions cannot be used to impersonate another location or bypass session expiry/revocation.
4. Manager, waiter, kitchen, and bar users can perform only the actions permitted for their role.

This is a focused beta, not completion of every domain described in the full product specifications.

## 2. In-scope capabilities

### 2.1 QR and customer session security — P0

- Each active service location has its own opaque QR token.
- The QR resolves to a safe public location label and menu context.
- QR tokens are stored as hashes; raw tokens are not logged.
- Authorized management users can revoke/rotate QR tokens.
- QR token and customer-session token remain separate capabilities.
- A guest device obtains a customer session through the QR flow.
- Customer order creation requires a valid customer session; location is derived server-side from that session, never trusted from a client-supplied location ID.
- The approved fixed maximum customer-session lifetime is 24 hours. Activity does not extend expiry.
- Revoked QR tokens, inactive locations, expired/revoked sessions, and cross-location access are rejected.
- Apply practical baseline rate limits and security-event logging to public QR/session/order endpoints.

**Acceptance checks**
- Unknown, revoked, rotated-old, or inactive-location QR cannot start a valid ordering session.
- Missing, expired, or revoked customer session cannot create an order.
- Tampering with client-supplied location identifiers cannot change the server-derived location.
- A session created for Location A cannot access or create orders for Location B.
- Raw QR/session tokens do not appear in application logs or API responses beyond the intended one-time/session issuance response.

### 2.2 Core customer order flow — P0

- Guest scans QR and sees the matching location label.
- Guest browses the available menu and submits product/quantity lines with optional basic order/item note where already supported.
- Backend validates session, location, product availability, quantity limits where already configured, and authoritative prices.
- Backend creates a uniquely identifiable order and derives its location from the customer session.
- Products are routed to their configured preparation unit; Beta initially supports Kitchen and Bar.
- Staff can progress the order through the minimal lifecycle:
  - `NEW`
  - `PREPARING`
  - `READY`
  - `DELIVERED`
  - `CANCELLED` (only where cancellation rules permit)
- Guest can view safe status for their own order.
- Customer cancellation is allowed only before preparation starts; after preparation starts, staff intervention is required.
- Order submission and other retriable create operations must not create duplicates on safe retry. Use the existing idempotency contract where implemented; do not silently accept conflicting reuse of an idempotency key.

**Beta simplifications**
- A customer-facing view of every order placed by every device at the same umbrella is deferred; Beta exposes only the guest's own order(s) through their permitted session/order capability.
- Partial delivery, merge/split, transfer between umbrellas, advanced order amendments, and complex work-order replacement are deferred.
- The order's operational status is separate from any payment or bill status.

**Acceptance checks**
- A valid QR/session creates an order associated with exactly the expected location.
- A mixed Kitchen/Bar basket creates the correct preparation work for each unit.
- Invalid product, quantity, or price input is rejected server-side.
- Repeated submission with the same idempotency key and same payload does not create a second order.
- Customer cannot cancel after preparation has started.
- Guest tracking exposes no other guest's personal data, payment data, staff-only notes, or capability tokens.

### 2.3 Minimum operational notifications — P0

- A newly accepted order becomes visible to the correct preparation unit(s).
- Kitchen sees only Kitchen work; Bar sees only Bar work.
- Waiter can identify orders that are ready for delivery.
- Important status changes are reflected in staff screens.
- Reconnection/reload reconciles the staff screen with authoritative server order state.
- Duplicate event delivery or refresh must not duplicate an order or regress its state.
- The order queue remains the source of truth; notification delivery failure must not lose or roll back an accepted order.

**Beta simplifications**
- Start with the smallest reliable in-app/staff-screen notification mechanism compatible with the existing application.
- Web Push, sound preferences, advanced notification inbox, configurable escalation chains, shift-lead routing, and external SMS/email/WhatsApp are deferred.
- Do not introduce a message broker or additional infrastructure solely for Beta unless current architecture demonstrably requires it.

**Acceptance checks**
- A new order is visible to its assigned unit without manual database intervention.
- Kitchen cannot retrieve Bar-only work through the staff API, and vice versa.
- A ready order is visible to the waiter workflow.
- A reconnect or refresh restores current server state after a temporary connection loss.
- Duplicate/out-of-order updates do not duplicate orders or move the UI backwards.

### 2.4 Minimum user roles and authorization — P0

Beta has four staff roles:

| Role | Minimum Beta capabilities |
|---|---|
| Manager | View all operational orders; manage menu availability and QR/location configuration; manage staff access/roles |
| Waiter | View operational order readiness; claim/handle ready orders where supported; confirm physical delivery |
| Kitchen | View and progress only Kitchen work |
| Bar | View and progress only Bar work |

- Authorization is enforced by the backend for every protected read and mutation.
- Frontend navigation and hidden controls are usability measures only, never the security boundary.
- Users must have an authenticated staff session and a role scoped to the correct business/venue.
- Role changes and sensitive management actions must be auditable.
- The exact endpoint-to-role mapping must be recorded in the implementation's permission matrix before role-gated endpoints are considered complete.

**Beta simplifications**
- No custom role builder or per-user permission editor.
- Shift Lead is not a separate Beta role; escalation and delegation workflows are deferred.
- Detailed approval thresholds and granular financial permissions are deferred with payment functionality.

**Acceptance checks**
- Each of the four roles can perform its permitted actions.
- Kitchen and Bar cannot read or mutate the other unit's work.
- Waiter cannot access manager-only QR, menu, or staff-management operations.
- Unauthenticated and cross-venue requests are rejected server-side.
- Manager actions that change access or QR credentials are auditable.

## 3. Explicitly deferred until after Beta

The following remain valid product ideas/decisions but are not Beta release blockers:

- Full adisyon lifecycle, one-open-adisyon concurrency, bill merge/split, automatic closure.
- In-app payment collection, payment ledger, partial payments, refunds, reversals, reconciliation.
- Stock reservation, stock movement, automatic consumption, inventory reports.
- Partial delivery and quantity-level delivery accounting.
- Advanced order merge/split, umbrella transfer, complex staff intervention/replacement work orders.
- Advanced product options/extras and complex price-change approval workflows.
- Advanced preparation analytics, forecasting, financial/operational reports, CSV/XLSX/PDF exports.
- Web Push, sound configuration, advanced notification center, escalation thresholds and shift-lead chain.
- Customer-wide shared umbrella order timeline across multiple devices.
- External integrations (POS, accounting, SMS, email, WhatsApp) and additional infrastructure not required by the core flow.

Deferral does not authorize removing existing data or breaking current contracts. Any later implementation must preserve the full product decisions unless the Product Owner explicitly changes them.

## 4. Beta delivery sequence

Work in small vertical slices. Each slice includes backend, frontend, automated tests, and security checks relevant to that slice.

1. **Session/QR security foundation:** finish the fixed 24-hour session lifetime change and its migration/tests; verify QR resolution, revocation, and location binding.
2. **User Profiles minimum:** implement the four roles, staff authentication boundary, venue/unit scope, and backend permission matrix.
3. **Core Order Flow:** complete customer submission, validation, idempotency, Kitchen/Bar routing, minimal state transitions, and own-order tracking.
4. **Minimum notifications:** deliver new-order and ready-order visibility, status refresh/reconciliation, and unit-based filtering.
5. **Beta hardening:** run end-to-end customer and staff acceptance scenarios, negative authorization tests, and regression tests across the frontend and backend.

The sequence may be adjusted only when a dependency requires it; do not start deferred domains merely because their full specifications already exist.

## 5. Beta release gate

Beta is not ready until all of the following are demonstrated in an explicitly isolated test environment:

- QR → customer session → order submission → correct location association.
- Correct Kitchen/Bar routing for single-unit and mixed-unit baskets.
- Staff role login and server-enforced role/unit restrictions.
- New-order and ready-order visibility, including recovery after reconnect.
- QR rotation/revocation and fixed 24-hour session expiry behavior.
- Rejection of missing/expired sessions, cross-location access, forged location IDs, and unauthorized staff actions.
- No duplicate order on safe retry.
- Frontend and backend automated tests pass; CI status is verified.
- Manual UI acceptance is recorded for customer, waiter, Kitchen, Bar, and Manager flows.

A local test, CI result, or code review is not a substitute for customer-facing end-to-end acceptance. Do not use Railway's single production environment/database as a test environment. Do not generate or use test QR records against live data.

## 6. Scope governance

- This document is the Beta scope baseline and narrows delivery priority; it does not erase or rewrite the 52 approved product decisions in `ORDER_FLOW_SPEC.md`.
- If a full-product requirement conflicts with this Beta scope, implement only the smallest behavior that satisfies the Beta acceptance criteria, while preserving security and data integrity.
- Any proposed Beta scope expansion must be explicitly approved by the Product Owner.
- All development PRs target `test`. The `production` branch and Railway environment/database remain off-limits unless the Product Owner explicitly authorizes a separate release action.
- Merge decisions remain with the Product Owner. After each merge, run the agreed UI/regression acceptance before proceeding to the next dependent slice.
