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

## Restricted Gmail delivery

The local review backend running the mail implementation from `5cfd26f` used authenticated Gmail SMTP on port 587 with mandatory STARTTLS and one permitted recipient. The owner initiated recovery and confirmed delivery in the actual Gmail inbox. The backend records acceptance only after the SMTP send returns successfully.

| Redacted event | Count in the reviewed Gmail session |
|---|---:|
| Reset link accepted | 1 |
| Password reset confirmation accepted | 1 |
| Authentication failures | 0 |
| Other delivery failures | 0 |

This verifies the Gmail transport and inbox delivery during recovery. The owner did not separately identify the arrival of each message. No registration OTP or business email acceptance appeared in this session. No recipient, credential, OTP, reset link or raw log is included here.

### Workflow coverage

| Workflow | Trigger and recipient | Evidence |
|---|---|---|
| Registration and resend | New customer, vendor applicant or authorized new administrator receives a six-digit code. Resend is available while verification is pending. | Mailpit and browser checks. Gmail OTP receipt was confirmed [later](PHASE10B_DEPLOYMENT_REPORT.md). |
| Forgot password | An eligible account receives a single-use reset link with a 15-minute default expiry. There is no numeric reset OTP. | Gmail acceptance and role-based recovery tests. |
| Reset confirmation | After a committed password reset, the account receives a security notice. | Gmail acceptance and Mailpit tests. |
| Booking confirmation | The customer receives confirmation for a rental or service appointment after verified capture. | Payment integration tests use a mock mail sender. |
| Booking cancellation | A committed cancellation sends a customer notice. Expiry is a separate state. | Repeated cancellation tested with a mock sender. |
| Payment confirmation | One customer email combines booking and applied payment, including the INR amount and Test Mode disclosure. Unapplied or late captures do not trigger success mail. | Replay tests and capture-path review. |
| Custom service quotation | The workshop receives the request. The customer receives the quotation amount and request link. | Mock sender verified recipients, amount, request link and subsequent service payment confirmation. |
| Vendor approval and rejection | The applicant receives the decision status. Repeating the same decision returns the existing result. | Mailpit captured one message per applicant after each decision was submitted twice. |

The targeted Maven verification passed 57 tests with no failures, errors or skips. This comprised 18 infrastructure tests, four mail tests and 35 payment integration tests. The payment suite uses simulated gateway evidence and a mock mail sender. Fifty signed webhook deliveries produced one applied payment and one confirmation notice. Fifty competing appointment requests produced one active claim. The automated checks did not contact Gmail.

The restriction filters outbound email only. In-app notifications still commit. Suppressed messages are not queued for later release. See the [Azure rollout checks](CLOUD_DEPLOYMENT.md#enabling-transactional-email-for-all-roles).
