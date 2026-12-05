# User Profiles — Beta permission contract

- Status: implementation foundation
- Base branch: `test`
- Parent: `docs/BETA_MVP_SCOPE.md`

## Identity and scope

A staff identity is stored in `staff_users`. The username is unique and the password is stored only as an adaptive password hash. Inactive users cannot authenticate.

A user's role is assigned per `venue_locations` record through `staff_user_location_roles`. The same staff identity may have different roles at different locations. The assignment is the authorization boundary; clients must never select or override the effective location/role.

The schema intentionally does not introduce a separate business/account aggregate: the current backend has `venue_locations` but no business entity. Business-wide grouping must be added only with an explicit domain model decision, not inferred from umbrella rows.

## Beta roles

| Role | Intended capability |
|---|---|
| MANAGER | Manage staff and location configuration; view operational orders for assigned location(s) |
| WAITER | View ready work and confirm delivery for assigned location(s) |
| KITCHEN | View and progress Kitchen work only for assigned location(s) |
| BAR | View and progress Bar work only for assigned location(s) |

The database check constraint permits only these four roles. No custom roles or Shift Lead role are introduced.

## Endpoint authorization matrix

| Capability | MANAGER | WAITER | KITCHEN | BAR |
|---|---:|---:|---:|---:|
| Read operational orders in assigned scope | Yes | Ready workflow only | Kitchen only | Bar only |
| Progress Kitchen work | No | No | Yes | No |
| Progress Bar work | No | No | No | Yes |
| Confirm delivery | No | Yes | No | No |
| Manage staff access | Yes | No | No | No |
| Manage menu/QR/location configuration | Yes | No | No | No |

Every protected endpoint must enforce both role and assigned location on the server. Frontend route guards and hidden controls are not security controls.

## Delivery slices

This PR adds only the persistence foundation and migration coverage. It does not yet expose staff CRUD/login endpoints or replace the existing environment-configured administrator authentication. Those behaviors must be added in a subsequent PR with integration tests before this foundation is considered operational.
