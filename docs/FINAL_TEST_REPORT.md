# DriveHub release verification · 13 December 2026

This report records Phase 9 verification at commit bb1ee37, following Phase 8 at 1293fc9. [Phase 9 CI](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49131631946) subsequently passed all 46 backend tests and frontend checks. The [Phase 10A report](PHASE10A_REPORT.md) covers the subsequent migration and 48-test suite.

## Database preservation

The regular Docker MySQL and Redis services reported healthy. The backend ran on loopback with development bootstrap and external payments disabled. Standard Flyway startup applied V6 after the existing V1–V5 history. Health returned HTTP 200. No applied migration was edited.

| Development observation | Before | After |
| --- | ---: | ---: |
| Successful migrations | 5 | 6 |
| Accounts / active accounts with stored hashes | 8 / 8 | 8 / 8 |
| Cars | 2 | 2 |
| Bookings | 1 | 1 |
| Captures | 1 | 1 |
| Applied amount in paise | 749964 | 749964 |

The review, unread notification and refund flag queries succeeded. The inspected vehicle remained inactive and PENDING. No owner password was used to impersonate existing customers. Login was verified with disposable accounts. Existing user credential usability was not independently tested. No regular data or Docker volumes were deleted. The upgrade regression also migrated an independent V5 database with a fixture account, and fresh installs reached V6.

## Local regression

Both the baseline run and the rerun with dependency overrides passed Maven Wrapper verify on Java 21. The final result was 46 tests, 0 failures, 0 errors and 0 skipped. The suite includes 10 rental, 2 token, 8 infrastructure, 25 payment and appointment, and 1 upgrade test. Deliberate duplicate-key and rollback tests generate expected SQL errors. Container shutdown produced connection warnings after the test databases stopped.

| Experiment | Measured results |
| --- | --- |
| 100 simultaneous rental requests | 1 HTTP 201, 99 HTTP 409, 1 active booking, 3 claimed dates, 0 duplicate days, partial allocations or orphaned claims |
| 50 simultaneous service requests | 1 HTTP 201, 49 HTTP 409, 1 active booking, 1 matching slot claim, 0 orphans |
| 50 signed deliveries | 50 HTTP 204, 1 inbox record, 1 applied effect, 1 payment, 1 confirmation notice, 2 rental days retained |
| Duplicate reviews | 1 HTTP 201 and 1 HTTP 409 |
| Separate HTTP smoke | 8 simultaneous POSTs through the loopback Vite proxy to the packaged API, one account with distinct keys, 1 HTTP 201 and 7 HTTP 409 |

The first four experiments use MockMvc, independent transactions, MySQL 8.4 and deterministic gateway doubles. Each tested an invariant in a single application process. The HTTP check counted responses only. Neither quantifies production throughput. Tests also passed cancellation and expiry contention, stale capture handling, vendor blocking, rollback, authorization, notification isolation, review visibility, admin refund accounting and Redis-unavailable operation. JdbcClient spy assertions passed for two calls each on catalog, public review and admin booking pages and twelve on admin analytics.

## Provider evidence

- **Rental, owner-reported.** On 13 December the owner verified ₹7,499.64 through Test Mode Netbanking and matched the confirmed booking and captured payment to the provider dashboard. See the [original evidence](PHASE8_TEST_REPORT.md).
- **Service, executed locally.** An isolated service priced at 1000 paise was reserved through Chrome. The backend returned HTTP 201 READY with the expected Test Mode key prefix and amount. Razorpay hosted Checkout opened, and the simulated Netbanking success flow completed. The server returned HTTP 200 PROCESSED. The customer saw CONFIRMED and an applied payment, the vendor saw CAPTURED and the admin API returned exactly one applied matching payment. See [confirmation](screenshots/confirmed.png) and [payment history](screenshots/payment.png). This check preceded the Maven library overrides. The patched build reran the automated payment suite, not a second provider payment.
- **External webhook delivery remains unverified.** Phase 9 had no configured public endpoint. [Phase 10B](PHASE10B_DEPLOYMENT_REPORT.md) later enabled the endpoint and tested rejection of invalid signatures. Browser verification cannot prove webhook delivery. Use the restricted [acceptance procedure](DEPLOYMENT.md) after authorization.

## Browser and build

Clean npm installation, ESLint, TypeScript and Vite production build passed. Full and production-only npm audits each reported zero findings. The package has no independent frontend unit-test script. [Security review](SECURITY.md) records three outstanding Spring matches, framework support, lint deprecation and the Flyway warning.

Playwright drove Chrome against isolated localhost services. Screenshots use disposable data and mask account and payment reference lines. Landing, catalog, quote, service slots, rental and service details, customer, vendor and admin dashboards, notifications, review empty state, confirmation and payment history fit their sampled 1360, 820 or 390 pixel viewports. The first keyboard Tab focused a link. Role checks exercised registration, application status, approval and rejection, inventory creation and editing, date block and release, vendor reactivation through public reapproval, appointment publication and blocking, booking visibility and cancellation. The first additional role run timed out and a second expected a standalone blocked label. A final run verified the status on its schedule card and passed.

The browser exercise sampled navigation, focus and forms. It was not an exhaustive keyboard, contrast, screen reader or every-button audit. Paid refund review, duplicate reviews, populated moderation, completion, late capture and reconciliation received automated API coverage. The browser inspected empty review and case queues. Real checkout used only Test Mode.

## Container and repository checks

The release Compose build ran with random isolated credentials and payments disabled. Backend, web, MySQL and Redis were healthy. Only the web host port was mapped, to 127.0.0.1:18091. The homepage, direct /cars route, API health, cars and services returned 200. Actuator and Swagger returned 404 through the proxy. Anonymous admin dashboard returned 401. Verification stopped the temporary containers and retained their volumes.

The root .env is ignored and untracked. A local comparison searched tracked candidates, history and frontend assets for configured values and recognizable key patterns without printing values. Gitleaks 8.24.3 checked all seven pre-release commits. Its single generic-key match at a0264d7, .env.example line 17 was an empty JWT_SIGNING_SECRET assignment. No actual secret was identified. Scanning cannot prove absence of all private material. The same line was checked against the original blob and the TTL setting followed it. No rule or fingerprint was excluded. The destination had no refs before publication. The workflow uses read-only repository permissions, pinned action commits, Java 21, Docker and Node 22. The release was subsequently published on GitHub.

### Release audit scope

The [security register](SECURITY.md) retains the original three Spring findings and links to their remediation in Phase 10A.

The staged diff passed `git diff --cached --check`. The 39 changed files were reviewed against the release scope. Reading the tree from `git write-tree` covered all 149 files, including unchanged sources. The local comparison found no configured secret matches or excluded artifacts. Gitleaks 8.24.3 reported no leaks in a read-only export of the exact staged files or in the separate frontend production bundle. The history finding above remains documented without a suppression.

All [13 screenshots](screenshots/) were reviewed visually and with local text recognition. The dashboard masks cover test account lines and payment reference fields. The review page shows the genuine empty state. The captured checkout result shows application confirmation. No provider receipt was included.

## Reproduce

Start Docker and select JDK 21 and Node 22. From a PowerShell 7 shell at the root run the following.

```powershell
Set-Location backend
.\mvnw.cmd -B -ntp verify
Set-Location ../frontend
npm.cmd ci
npm.cmd audit
npm.cmd audit --omit=dev
npm.cmd run lint
npm.cmd run typecheck
npm.cmd run build
Set-Location ..
./scripts/audit-runtime.ps1
git check-ignore .env
git ls-files -- .env
git diff --check
git ls-remote origin
```

Use [the demo guide](DEMO_GUIDE.md) for application steps and [the deployment guide](DEPLOYMENT.md) for the isolated stack. Test evidence changes over time. Repeat the dependency queries before any hosted release.

## Subsequent verification

The [Phase 10A.2 local report](PHASE10A2_TEST_REPORT.md) covers the 61-test suite, inventory contention, signed event replay and browser review. This report retains the evidence from its original milestone.
