# Phase 10A.2 local verification

The branch feature/customer-experience-enhancements builds on add25b8. The published baseline had 52 tests. Nine additional tests bring the total to 61. No remote CI run was requested for this branch.

## Automated results

| Check | Local result |
|---|---|
| Java 21 Maven Wrapper verify | BUILD SUCCESS. 61 passed, zero failures, errors or skips. RentalBookingTest 10, TokensTest 2, InfrastructureTest 15, PaymentIntegrationTest 33 and UpgradeTest 1. |
| MySQL and Redis | Fresh Testcontainers migrations through V9 and forward upgrade coverage. An isolated copy of the V6 demo upgraded through V9. Existing Redis fallback tests retained. |
| Rental contention | 100 attempts, one creation, 99 conflicts, three claimed days. Zero duplicate days, partial writes or orphans. |
| Workshop contention | 50 attempts, one creation, 49 conflicts, one active claim and zero orphans. |
| Signed webhook replay | 50 acknowledgements, one inbox entry, one payment effect and one confirmation notice. |
| Identity | Verification expiry, attempts, replay, resend, concurrency, throttling, reset, session revocation and access policy with disposable accounts. |
| Quotes and aftercare | Scoped access, stale or invalid prices, shared slot contention, expiry, capture doubles, PDF content and access, competing approvals, duplicate completion and reporting. |
| Frontend | npm ci, ESLint, TypeScript and production build passed. Lint and production build including tsc passed again after the final sign-in feedback change. |
| Dependency review | npm audit reported zero findings. OSV returned no matches for 141 Java runtime coordinates in the phase check. Coverage is advisory-based. No fresh container CVE assessment for this branch. |

## Browser and infrastructure

Headless Chrome exercised the actual loopback React/Nginx and Spring application with the isolated database and local Mailpit. All five containers reported healthy. Web root, proxy health, direct health, checkout availability, OpenAPI JSON, Swagger UI and Mailpit returned HTTP 200. Both Compose configurations validated quietly. The local credential and key-pattern check covered repository files, reachable Git objects and the frontend bundle with zero matches. All 145 relative documentation links and anchors resolved. External link availability was outside this check.

- A new customer completed registration, typed a six-digit code, signed in, changed password, requested a reset, used the emailed fragment link and signed in again. Five messages reached Mailpit. No existing password was reset. A new vendor applicant pasted an incorrect code and received 400, then pasted the correct code and signed in to the pending approval screen.
- A customer submitted an OTHER request. A vendor reviewed it and quoted a slot. An admin inspected history. Acceptance produced a pending appointment. The browser intercepted the automatic order request before it reached the API and displayed retry guidance. Cancellation returned 200. A fresh session verified the saved CANCELLED state.
- A customer downloaded a PDF from synthetic paid history. A simulated refund request, approval and separate completion each returned 204. The administrator saw REFUNDED. An independent request remains available for review.
- Checked the home, registration, verification, recovery, About, Contact, OTHER and customer request layouts at 1920, 1366, 768, 390 and 360 pixels. No horizontal page overflow was detected. This was a Chromium layout check, not an accessibility certification or a physical-device test.

## Personal review

1. Sign in separately for each role. Sessions are in memory. Use the navigation links after sign-in. Register a new disposable example.invalid address for OTP and recovery tests.
2. Submit a workshop request and compare notifications and history in each role. Use a future open slot and allow enough time to complete payment. Accepted offers use the standard 15-minute deadline.
3. Inspect the test receipt in payment history. Compare requested, approved and completed simulated refunds with the dashboard totals.
4. If performing a separate personal Test Mode test, follow [checkout instructions](PAYMENT_TEST_REPORT.md#phase-10a2-additions). Verify server confirmation and a single receipt identity after retries.

## Limits

External SMTP, provider orders, real hosted checkout, webhook delivery, Azure resources and GitHub publication were outside this run. Provider operations in tests used deterministic fixtures. SMTP has no durable retry queue. The current PDF body substitutes unsupported non-ASCII characters. A future email editing feature must follow the [verification policy](AUTHENTICATION_RECOVERY.md). Review native ARM findings separately. Recheck exact release images, trusted ingress limits and mail delivery before public use.

## Subsequent mail verification

The [progress record](PROGRESS.md#transactional-email--local-review) covers the subsequent SMTP changes, test counts and delivery boundaries. The 61-test result above describes the original customer-experience checkpoint.
