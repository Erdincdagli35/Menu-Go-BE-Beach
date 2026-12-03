# Order Flow — State Machine and Slice Plan

- Project: Teras Otel / Menu Go Beach
- Date: 2026-12-03
- Base: `test`
- Scope: specification only; no runtime code, schema migration, API, Railway, or deployment changes.
- Parent specification: `docs/ORDER_FLOW_SPEC.md`

## 1. Purpose

This document closes the operational state-machine gaps needed before implementing the Order Flow vertical slice. It preserves the 52 approved product decisions in `ORDER_FLOW_SPEC.md`. It does not silently redefine those decisions.

## 2. Separate lifecycles

Do not use one status field to represent order preparation, item delivery, payment, and umbrella bill closure. These are separate lifecycles:

- Customer order: customer-facing aggregate progress.
- Order line: quantity-level preparation and delivery progress.
- Work order: preparation-unit queue and kitchen/bar progress.
- Adisyon: umbrella bill lifecycle.
- Payment ledger: append-only collection/reversal entries.
- Stock reservation/movement: reservation at preparation start, consumption at confirmed delivery.

## 3. Proposed state model

### 3.1 Customer order

| State | Meaning |
|---|---|
| NEW | Accepted and awaiting preparation |
| PREPARING | At least one required work order has started |
| READY | All required work orders are READY and no item has been delivered early |
| PARTIALLY_DELIVERED | At least one non-cancelled quantity delivered, but not all |
| DELIVERED | All non-cancelled quantities delivered |
| CANCELLED | Entire order validly cancelled before irreversible work, or staff-resolved cancellation |

The aggregate state is derived/guarded by the domain service. It must not be independently set by arbitrary client input.

### 3.2 Work order

| State | Allowed next states | Guard |
|---|---|---|
| NEW | PREPARING, CANCELLED | Unit assignment exists; actor has unit permission |
| PREPARING | READY, PAUSED, CANCELLED | Start timestamp exists |
| PAUSED | PREPARING, CANCELLED | Pause reason and actor recorded |
| READY | CANCELLED only by authorized staff resolution | Ready event is retained; cancellation reason required |
| CANCELLED | none | terminal |

FIFO ordering is per preparation unit, using server-created sequence and timestamp. No manual priority bump. Pause/resume must retain timestamps and reason.

### 3.3 Order line / quantity

Each line tracks ordered, cancelled, prepared, ready, and delivered quantities. Invariants:

- `0 <= delivered <= ready <= ordered - cancelled`.
- Partial delivery is permitted only for ready quantities.
- A line is complete when delivered + validly cancelled quantity equals ordered quantity.
- A line's product, unit price, options, extras, note, and preparation unit are snapshotted at acceptance.
- Edits after preparation starts are staff interventions. Preserve old line/work-order history and create replacement/revised work where needed.

### 3.4 Adisyon

| State | Transition | Guard |
|---|---|---|
| OPEN | CLOSED | All orders delivered or validly cancelled; no active preparation/delivery work; balance is zero; no pending payment/refund; reservations resolved |
| CLOSED | none | terminal; all linked customer sessions and push subscriptions revoked |

Enforce one OPEN adisyon per location with a database uniqueness constraint and transactional handling. A service-level check-then-insert is insufficient.

### 3.5 Payment

Payment entries are append-only. Corrections are represented by reversal/refund entries, never destructive updates or deletes. Partial payments are allowed. The payable balance is derived from ledger entries. Order delivery does not imply payment; adisyon closure requires zero balance.

### 3.6 Stock

- No stock reservation at order acceptance.
- Reserve stock when preparation starts.
- Convert reservation to physical consumption only when waiter confirms delivery.
- Release reservation on valid cancellation before delivery.
- Delivery/consumption must be idempotent; duplicate delivery confirmation cannot consume twice.
- A restock does not reopen a manually closed product.

## 4. Aggregate transition rules

| Event | Preconditions | Aggregate effect |
|---|---|---|
| Accept order | Valid QR-bound customer session or authorized staff actor; open adisyon; valid products/prices/availability | NEW |
| Start first work order | Work order NEW; actor has assigned unit permission | PREPARING |
| All work orders ready | Every required work order READY | READY, unless some quantity has already been delivered |
| Deliver ready quantity | Waiter/authorized actor; quantity ready; not previously delivered | PARTIALLY_DELIVERED or DELIVERED |
| Cancel before preparation | Customer session owns the order; no preparation started | CANCELLED or line quantity cancelled |
| Cancel after preparation starts | Authorized staff decision and reason | Reconcile work orders, reservations, and line quantities; never erase history |
| Close adisyon | All closure guards satisfied | CLOSED; revoke linked customer sessions |

The transition and side-effect update must be atomic or use an explicitly idempotent outbox/recovery mechanism. Use optimistic versioning or row-level locking to prevent conflicting edits, start, cancellation, delivery, and closure.

## 5. Required API behavior for implementation

The following are design requirements, not claims that endpoints already exist:

- Customer order creation requires `X-Customer-Session`; umbrella identity is derived server-side.
- Customer-supplied location, price, total, status, or preparation-unit fields are never authoritative.
- Every mutation returns the resulting aggregate and relevant line/work-order statuses.
- Invalid transition returns 409 with a stable machine-readable error code.
- Unauthorized role/scope returns 403; invalid customer session returns 401.
- Retriable create/deliver operations require idempotency keys. Same key + same canonical payload returns original result; same key + different payload returns 409.
- Customer shared-umbrella view excludes personal data, payment data, staff identity, internal notes, and capability tokens.

## 6. Slice acceptance criteria

### Backend
- State transition table is implemented in domain services, not controller conditionals.
- Transactional invariants and database constraints cover one-open-adisyon and duplicate delivery/consumption.
- Concurrent start-vs-cancel, delivery-vs-delivery, and close-vs-new-order tests exist.
- Migration is additive and tested against fresh and legacy-shaped local PostgreSQL databases.
- No Railway/production database is used for development verification.

### Frontend
- Customer sees order-level and item-level progress with timestamps.
- Customer edit/cancel controls disappear/disable after preparation starts; backend remains authoritative.
- Staff screens expose only actions allowed for the actor's role and preparation unit.
- Partial delivery is reflected without marking the whole order DELIVERED prematurely.
- Payment and delivery labels remain distinct.

### QA / security
- Positive and negative tests cover every transition and forbidden transition.
- Replay/double-click and concurrent requests do not duplicate orders, delivery, payment, or stock consumption.
- Cross-umbrella access is denied.
- Audit records retain actor, timestamp, operation, entity, old/new values, and reason where applicable.
- Manual QR-to-order-to-tracking acceptance is performed only in an explicitly safe test environment.

## 7. Implementation order

1. Reconcile existing JPA entities and current API with this state model.
2. Implement domain transition service and unit tests.
3. Add additive migration/constraints only after entity mapping review.
4. Add API endpoints and integration tests.
5. Implement staff/customer UI states.
6. Run local test suite, then review CI.
7. Perform safe test-environment acceptance after environment isolation is proven.

## 8. Explicit non-goals

No POS integration, automatic card collection/refund, external accounting integration, production deployment, Railway environment modification, or real customer data mutation is included.
