# Test-umbrella QR runbook (non-production)

## What is real today (inspected on `test`)

| Piece | State |
|---|---|
| `venue_locations`, `location_qr_tokens` (SHA-256 hashed, revocable, rotatable) | Real, in V3 |
| `GET /api/public/locations/resolve`, admin location CRUD + QR rotate | Real |
| Order tracking token (separate, per order) | Real |
| Customer session bound to a verified QR; order umbrella derived from it | **Added in this PR** (V5). Before, `locationToken` in the body was optional and anonymous orders were accepted |
| Test umbrellas (TEST-U01..U03) with usable tokens | **Added in this PR** as a profile-gated fixture. Nothing like it existed |
| QR image generation / printing | **Not implemented.** The backend returns the raw token once (`POST /api/admin/locations`, `.../qr-token`); the QR image is just that URL encoded |
| Angular `/menu/beach?spot=` handling, session call, `X-Customer-Session` header | **Not implemented** (frontend, Ekin). Until it exists, the journey is testable with curl only |
| Open adisyon, idempotency keys, staff-created orders, rate limits | Not in this PR (see follow-ups in the PR description) |

## Safety

The fixture runs only with Spring profile `test-fixtures` **and** `app.test-fixtures.enabled=true`. It aborts startup if any `RAILWAY_*` runtime variable is set or the datasource URL looks like a Railway host. It never runs in the default profile. Never enable it against a shared or Railway database. Do not set `SPRING_PROFILES_ACTIVE=test-fixtures` on any Railway service.

## Run locally

```bash
docker run -d --name menugo-pg-test -e POSTGRES_PASSWORD=localtest -e POSTGRES_DB=menugo_test -p 127.0.0.1:55432:5432 postgres:16
mvn -DskipTests package
DB_URL=jdbc:postgresql://127.0.0.1:55432/menugo_test DB_USERNAME=postgres DB_PASSWORD=localtest \
ADMIN_USERNAME=admin ADMIN_PASSWORD='<local-only>' SESSION_COOKIE_SECURE=false SESSION_COOKIE_SAME_SITE=lax \
SPRING_PROFILES_ACTIVE=test-fixtures APP_TEST_FIXTURES_ENABLED=true \
APP_TEST_FIXTURES_FRONTEND_BASE_URL=http://localhost:4200 \
java -jar target/demo-0.0.1-SNAPSHOT.jar
```

On start the app seeds the menu (existing `DataLoader`, only if empty), creates or reactivates `TEST-U01 - Şemsiye 01`, `U02`, `U03`, rotates their QR tokens and writes `target/test-fixtures/test-umbrella-qr-links.txt` (one `name  url` per line; `target/` is git-ignored; tokens are not logged). Restarting rotates the tokens, so old printed test QRs stop working.

## Generate a real QR from a link

Any QR tool works on the URL in that file, for example `qrencode -o u01.png '<url>'`, or the browser. Scan it with a phone that can reach the frontend; for a phone, set `APP_TEST_FIXTURES_FRONTEND_BASE_URL` and `APP_CORS_ALLOWED_ORIGINS` to the frontend origin the phone uses. Treat the file and PNGs as secrets of a test environment; never commit them.

## Manual test steps (curl, works now)

```bash
B=http://localhost:8080
T1=$(sed -n 1p target/test-fixtures/test-umbrella-qr-links.txt | sed 's/.*spot=//')
T2=$(sed -n 2p target/test-fixtures/test-umbrella-qr-links.txt | sed 's/.*spot=//')
curl -s "$B/api/public/locations/resolve?token=$T1"                     # 200 TEST-U01
curl -s "$B/api/menu/beach?lang=TR" | head -c 300                         # menu, public
S1=$(curl -s -X POST $B/api/public/customer-sessions -H 'Content-Type: application/json' -d "{\"qrToken\":\"$T1\"}" | python3 -c "import sys,json;print(json.load(sys.stdin)['sessionToken'])")
curl -s -o /dev/null -w "%{http_code}\n" -X POST $B/api/orders -H 'Content-Type: application/json' -d '{"items":[{"productId":1,"quantity":1}]}'   # 401 no session
curl -s -X POST $B/api/orders -H 'Content-Type: application/json' -H "X-Customer-Session: $S1" \
  -d '{"items":[{"productId":1,"quantity":2,"unitPrice":0.01}],"totalAmount":0.01}'                                   # 201, locationName TEST-U01, server total
```
Expected: order is on TEST-U01 with the database price and total; forged `unitPrice`/`totalAmount`/`locationId` are ignored; U01's tracking token returns 404 on a U02 order; after rotating U01's QR (`POST /api/admin/locations/{id}/qr-token`, admin session + CSRF) the old session gets 401.

## Manual test steps (real phone scan, once Ekin's frontend slice exists)

1. Start the backend as above and the Angular app on the same network; scan `TEST-U01`.
2. The page shows "TEST-U01 - Şemsiye 01" and the menu; the address bar no longer contains the token.
3. Add items, submit; the confirmation shows the server total and the umbrella.
4. Admin panel (`GET /api/orders`) shows the order under TEST-U01 and not U02/U03.
5. Repeat with U02 on a second device; confirm isolation. Rotate U01's QR and confirm the first phone gets a visible "scan again" state.

## Known limits

A static QR is a bearer token: it proves possession of the code, not presence at the umbrella. Sessions currently have no absolute TTL (spec OD-01) and are not rate limited (SEC-03); session token is a header, so no CSRF cookie risk, but any XSS on the frontend could read it from storage.
