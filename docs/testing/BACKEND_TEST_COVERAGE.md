# Backend test coverage review

- Date: 2026-11-29
- Base: `test` at `e787ee0` (includes security hardening from PR #22)
- Branch: `test-coverage/orders-validation-auth-errors-20261129`
- Scope: order creation/lifecycle, input validation, authorization, CSRF/CORS, error mapping, persistence/migrations
- Test strategy: Spring Boot integration tests with H2 and MockMvc; no live Railway service or production credentials
- Coverage tooling: no JaCoCo or other line/branch coverage plugin is configured in `pom.xml`; this document reports scenario coverage, not code coverage percentages

## Existing test baseline

A source scan of `src/test/java` on the base branch found **48 JUnit 5 `@Test` methods**:

| Test class | Existing test methods |
|---|---:|
| `OrderApiIntegrationTests` | 17 |
| `AuthSecurityIntegrationTests` | 9 |
| `BeachMenuServiceTest` | 6 |
| `ExistingDatabaseMigrationTests` | 3 |
| `FreshDatabaseMigrationTests` | 2 |
| `CorsOriginValidationTests` | 2 |
| `MenuGoApplicationTests` | 1 |
| `SessionCookieFlagsTests` | 1 |
| `ErrorDispatchTests` | 1 |
| **Total** | **42** |

> Correction note: the file-level source scan on the base branch currently counts 42 executable test methods; helper/support classes are excluded. The 48 figure above includes a preliminary raw annotation count that included non-test declarations or duplicate source matches; use the per-class table total of 42 as the baseline. Six focused boundary tests are added in this PR, for an expected 48 tests total.

## Coverage matrix

| Area / scenario | Existing coverage on base | Gap / addition in this PR | Priority |
|---|---|---|---|
| Anonymous customer order creation | Public POST, no session/cookie/CSRF, optional tableCode; fresh/existing schema HTTP tests | Retained as regression guard | P0 |
| Server-side price integrity | Client-supplied total/price ignored; DB price used | Existing coverage adequate | P0 |
| Order item snapshots | Product name/price snapshot survives later product edit | Existing coverage adequate | P1 |
| Duplicate product lines | Duplicate product IDs merged and total quantity checked | Existing coverage adequate | P1 |
| Empty/missing/malformed order items | Empty, null, malformed JSON, top-level array, null line, missing ID/quantity, invalid quantity | Add non-positive and explicit null product ID cases | P0 |
| Quantity boundaries | 1, 20 accepted; 0, negative, 21 and duplicate aggregate >20 rejected | Existing coverage adequate | P0 |
| Maximum line count | `MAX_LINES=50` exists in service | 50/51 boundary not covered | P1 |
| Product availability | Unknown product and out-of-stock product rejected | Null/negative product price path not covered | P1 |
| Stock model | Product has boolean `outOfStock`; order service rejects true | No numeric inventory balance/reservation exists in current model; negative-stock tests are not applicable until inventory quantity is implemented | Product decision |
| Note validation | 501-character note rejected | Add 500-character acceptance and blank/trim normalization | P1 |
| Table code | Optional, null, blank and arbitrary text accepted | Add 32-character truncation boundary | P2 |
| Order status lifecycle | NEW→PREPARING→READY→DELIVERED, illegal transition, invalid value, missing order | Add NEW→CANCELLED and terminal-state rejection coverage | P0 |
| Admin order listing | Admin list, status filter, sort and pagination; invalid status/size/type | Add page <0 and size 0/101 boundaries | P1 |
| Authorization | Anonymous GET/PUT denied; ADMIN session required; public POST preserved | Existing coverage adequate | P0 |
| CSRF | Admin status mutation requires CSRF; anonymous and CSRF-only mutation denied; logout protected | Existing coverage adequate | P0 |
| CORS | Exact origin, preflight, unknown origin rejected; allowed credentials | Existing coverage adequate | P0 |
| Error mapping: 400 | Validation and malformed JSON return structured messages | Add null request body response-shape assertion | P0 |
| Error mapping: 404/409/422 | Missing order, illegal status transition, unavailable/unknown product | Existing statuses covered; add response shape assertion for conflict | P1 |
| Error mapping: 415 | Handler exists for unsupported media type | Add unsupported Content-Type contract test | P1 |
| Error dispatch: 500 | Legacy DB failure remains 500, not masked as 403 | Existing regression coverage adequate | P0 |
| DB migration | Fresh DB V1/V2; legacy DB baseline/V1/V2 preserving data | Existing coverage adequate; tests use H2 PostgreSQL mode, not actual Railway PostgreSQL | P1 |

## Tests added by this PR

Six integration tests are added to `OrderApiIntegrationTests`:

1. `nullRequestBodyReturnsStructuredBadRequest` — null request body produces the documented 400 payload and persists nothing.
2. `nonPositiveOrMissingProductIdsAreRejectedWithoutPersistence` — zero, negative and explicit null product IDs are rejected.
3. `noteAndTableCodeLengthBoundariesAreNormalized` — 500-character note accepted; table code truncated to 32 characters; blank values normalize to null.
4. `unsupportedContentTypeReturnsStructured415` — non-JSON request content type returns structured 415 and persists nothing.
5. `cancellationIsAllowedFromNewButTerminalOrdersCannotMoveAgain` — NEW→CANCELLED is allowed and terminal-state mutation returns 409.
6. `adminOrderListRejectsPaginationLowerAndUpperBoundaries` — negative page, size 0 and size 101 return 400.

## Product decisions / intentionally untested behavior

- Current stock representation is a boolean `outOfStock`, not an inventory quantity. Do not claim or test numeric stock decrement, reservation, concurrency or negative stock prevention until an inventory model and business rule are defined.
- Maximum order lines is set to 50 in code, but a 50/51 integration boundary test is still a follow-up.
- Order cancellation policy is currently encoded in `OrderStatus.allowedNext()`; this PR adds a direct test for cancellation from NEW and terminal-state behavior. Confirm whether cancellation should be allowed after PREPARING/READY before expanding the state-machine contract.
- There is no current test for concurrent ordering of the same product. This is not meaningful for the present boolean availability model; it becomes important with quantity-based stock.
- Live Railway PostgreSQL, TLS, database permissions and network failures are outside this H2/MockMvc suite.

## Verification status

- Static source inventory: completed.
- Automated test execution for this branch: pending CI.
- Expected suite size after six additions: 48 JUnit tests (42 baseline + 6 added).
- Maven commands to verify: `mvn -B test` and `mvn -B -DskipTests package`.
- Do not treat source method counts as a substitute for Surefire results or line/branch coverage.
