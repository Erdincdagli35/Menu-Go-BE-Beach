# Order Notification — Event Contract and Delivery Design

- Project: Teras Otel / Menu Go Beach
- Date: 2026-12-03
- Base: `test`
- Scope: specification only; no runtime code, schema migration, API, Railway, or deployment changes.
- Depends on: Order Flow state machine and User Profiles permission matrix.

## 1. Goal

Deliver reliable, role-aware operational notifications for new orders, order changes/cancellations, preparation progress, ready-to-deliver work, and customer tracking. Notifications are derived from committed domain events; they are not the source of truth for order state.

## 2. Event catalogue

| Event | Producer | Primary recipients | Customer visibility |
|---|---|---|---|
| ORDER_ACCEPTED | Order Flow | Relevant preparation unit(s), waiter queue | Safe order received state |
| ORDER_CHANGED | Order Flow | Affected preparation unit(s), waiter/manager as needed | Safe updated item/order summary |
| ORDER_CANCELLED | Order Flow | All affected units, waiter, manager when required | Cancelled state |
| WORK_STARTED | Preparation Flow | Relevant unit; waiter only when useful | Item preparing |
| WORK_PAUSED | Preparation Flow | Unit lead/manager according to policy | Generic delayed state only if product decision permits |
| WORK_READY | Preparation Flow | Waiter queue; unit history | Item ready |
| ORDER_READY | Order Flow aggregate | Waiter queue | Order ready |
| DELIVERY_PARTIAL | Delivery Flow | Waiter/order history | Delivered item quantities |
| ORDER_DELIVERED | Delivery Flow | Waiter/order history | Delivered |
| ADISIYON_CLOSED | Adisyon Flow | Manager/waiter; revoke customer subscriptions | Closed view; sessions invalidated |

Events must carry identifiers and snapshots required for routing, but must never carry raw QR tokens, customer-session tokens, tracking tokens, passwords, payment credentials, or unnecessary personal data.

## 3. Routing policy

- Kitchen and bar receive only work assigned to their own preparation unit.
- A mixed order creates separate unit work; each unit receives only its relevant lines and notes.
- Waiter receives ORDER_READY only when the aggregate is ready, while partial-delivery work is separately visible where operationally needed.
- Manager receives escalations and exceptional events, not every routine event by default.
- Customer tracking is scoped to the customer's permitted umbrella/order view and follows the approved privacy contract.
- Recipient authorization is evaluated server-side at delivery/read time; frontend hiding is not authorization.
- Role names and exact permission matrix remain owned by User Profiles. This document does not grant new privileges.

## 4. Event envelope

Proposed envelope:

```json
{
  "eventId": "uuid",
  "eventType": "ORDER_ACCEPTED",
  "schemaVersion": 1,
  "occurredAt": "2026-12-03T10:15:30Z",
  "venueId": 12,
  "locationId": 45,
  "adisyonId": 81,
  "orderId": 104,
  "workOrderId": 207,
  "preparationUnit": "KITCHEN",
  "aggregateVersion": 3,
  "correlationId": "uuid",
  "payload": {}
}
```

Identifiers may be nullable when not applicable. The payload contains only event-specific, minimum necessary fields. Timestamps are UTC instants; business display uses the venue timezone.

## 5. Reliability and ordering

- Publish only after the business transaction commits.
- Prefer a transactional outbox written in the same database transaction as the state change.
- Each event has a stable unique `eventId`; consumers deduplicate by event ID.
- Delivery attempts use bounded exponential backoff with jitter.
- Persist attempt count, next attempt time, last error category, and terminal/dead-letter state.
- Do not retry permanent authorization/validation failures indefinitely.
- Preserve per-order/per-work-order event ordering using aggregate version; stale events must not regress UI state.
- Notification delivery is at-least-once; consumers must be idempotent.
- A notification failure must never roll back an already accepted order or preparation state.
- Provide an operational replay path for transient delivery failure with audit trail.

## 6. Acknowledgement and escalation

- Staff acknowledgement records user, timestamp, notification/event, and recipient unit.
- Acknowledgement is distinct from starting preparation or claiming waiter delivery.
- Escalation thresholds are configurable by venue/unit; initial defaults must be explicitly approved before implementation.
- Escalation sequence follows the product decision: waiter → shift lead → manager.
- Escalation alerts do not automatically cancel or mutate an order.
- Mute controls may silence sound but cannot suppress critical queue state or audit history.
- Staff may mark a notification read; read state does not imply the underlying work is complete.

## 7. Channels

1. In-app real-time notification center: initial required channel.
2. Sound: configurable per device/user and subject to mute controls.
3. Web Push: optional opt-in channel; subscription is linked to a staff/customer capability and invalidated on logout/adisyon closure as applicable.
4. External SMS/email/WhatsApp: out of initial scope.

The order board remains authoritative if push, websocket, or browser connectivity is unavailable. On reconnect, clients fetch current state and reconcile by aggregate version.

## 8. Security and privacy

- Authenticate staff delivery/read/acknowledgement actions with staff session and role/unit authorization.
- Customer channel never receives internal staff notes, staff identities, payment data, private audit metadata, or another customer's session identifiers.
- Do not place bearer tokens or personal data in event names, URLs, logs, or push payloads.
- Push payloads should contain a generic notification plus opaque application navigation context, not sensitive order details.
- Rate-limit subscription creation and notification acknowledgements.
- Validate venue/location scope for every event subscription and fetch.

## 9. Proposed API surface

Design proposal only; endpoint names must be reconciled with existing routing before coding:

| Endpoint | Purpose | Access |
|---|---|---|
| GET /api/staff/notifications | Paginated inbox filtered to authorized unit/role | Staff session |
| POST /api/staff/notifications/{id}/acknowledge | Acknowledge receipt | Authorized staff |
| POST /api/staff/notifications/{id}/read | Mark read | Authorized recipient |
| POST /api/staff/push-subscriptions | Register opt-in Web Push | Staff session |
| DELETE /api/staff/push-subscriptions/{id} | Revoke subscription | Owner or manager |
| GET /api/customer/orders/{id}/events | Optional safe tracking stream/poll endpoint | Order-scoped capability |

The customer event endpoint is optional; current order tracking API may remain the source if it can expose safe progress without leaking data.

## 10. Acceptance criteria

### Backend
- Domain events are emitted for every event in the catalogue.
- Outbox persistence and event publication are tested across transaction commit/rollback.
- Duplicate event delivery does not duplicate notifications.
- Retry exhaustion moves to a visible terminal state and can be safely replayed.
- Unit/role/location routing is enforced server-side.
- Event ordering prevents stale state regressions.

### Frontend
- Notification center shows unread/read state, event time, order number, umbrella label, and relevant safe summary.
- Kitchen/bar views contain only their own work orders and relevant notes.
- Waiter view distinguishes ready, partially delivered, and delivered.
- Acknowledgement/read actions provide clear feedback and are not confused with work-state transitions.
- Reconnect refreshes authoritative state; offline clients do not silently claim delivery.

### QA / security
- Test every event type and recipient matrix.
- Test duplicate, delayed, out-of-order, failed, and replayed events.
- Test revoked staff sessions, cross-venue/unit access, and customer privacy boundaries.
- Test push opt-in/out and subscription invalidation.
- Verify notification failures never alter order state.

## 11. Implementation slices

1. Domain event definitions and transactional outbox.
2. In-app notification persistence, recipient routing, inbox and acknowledgement.
3. Real-time delivery and reconnect reconciliation.
4. Escalation policy and operational controls.
5. Optional Web Push.
6. End-to-end QA and security review.

## 12. Dependencies and open decisions

- User Profiles must finalize manager/waiter/kitchen/bar permission matrix and shift-lead representation.
- Order Flow must provide stable work-order IDs, aggregate versions, and committed state transitions.
- Product owner must approve initial escalation thresholds and whether customer-facing delayed status is shown.
- Web Push remains opt-in and can be deferred without blocking the in-app notification center.
