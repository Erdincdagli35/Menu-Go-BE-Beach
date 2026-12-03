# Staff Management API — Beta slice

- Status: implementation slice
- Base branch: `test`
- Parent: `docs/USER_PROFILES_PERMISSION_MATRIX.md`

## Authentication boundary

All endpoints in this slice are protected by the existing Spring Security `ADMIN` session and CSRF protection. This is a deliberate transitional boundary: staff login and role-based authorization are not introduced here. The next authorization slice must replace the ADMIN-only management boundary with the Manager role after staff authentication exists. Do not treat a request-supplied role as authenticated identity.

## Endpoints

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/admin/staff?locationId={id}` | List staff assigned to one active location |
| POST | `/api/admin/staff` | Create a staff identity and its initial location-role assignment |
| PUT | `/api/admin/staff/{staffId}` | Update display name and active state |
| PUT | `/api/admin/staff/{staffId}/locations/{locationId}/role` | Create or replace the user's role at a location |
| DELETE | `/api/admin/staff/{staffId}` | Soft-deactivate the identity globally |

## Create request

```json
{
  "username": "barista.1",
  "password": "AtLeast12Chars!",
  "displayName": "Barista One",
  "locationId": 123,
  "role": "BAR"
}
```

Usernames are normalized to lowercase and must match `[a-z0-9._-]{3,80}`. Passwords must be at least 12 characters and no more than 72 UTF-8 bytes (BCrypt input limit). Passwords are stored only as BCrypt hashes and are never returned.

Allowed roles: `MANAGER`, `WAITER`, `KITCHEN`, `BAR`.

## Invariants

- A staff identity can have one role per location; role assignment is upserted.
- A staff identity may have different roles at different locations.
- Only active locations can receive staff assignments.
- Inactive staff identities remain visible in the location list with `active=false`.
- Deactivation is soft and global to the staff identity; it does not delete audit-relevant identity or role rows.
- No password hash, raw password, session credential, or QR token is included in API responses.
- Location and role scope are selected from the path/body only for the management action; they are not trusted as the effective identity of a future staff session.

## Explicitly deferred

Staff login, password change/reset, manager authorization based on staff role, role-specific order access, and frontend screens are separate follow-up slices.
