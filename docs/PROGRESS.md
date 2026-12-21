# Development progress

## Phase 10B · Hosted demonstration · 21 December 2026

- [x] Published the [downloadable release](https://github.com/Kamal-Raj-A/DriveHub/commit/416c33c6154aa148add3bb5cd461f39daf206d1c) and verified the public clone. [Main CI](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/50587893811) passed 73 backend tests and all frontend checks.
- [x] Deployed the [Azure demo](AZURE_DEMO.md) with HTTPS. The owner verified multi-user email, approvals and a confirmed Razorpay Test Mode rental. The [verification record](PHASE10B_DEPLOYMENT_REPORT.md) separates those workflows from public endpoint checks.
- [x] Documented the availability incident and recovery after the owner restarted the VM. The cause remains unknown.
- [x] Passed [35 read-only checks after recovery](PHASE10B_DEPLOYMENT_REPORT.md#post-recovery-public-verification), including five rounds of public pages and APIs, HTTP redirection and four restricted GET routes.
- [ ] Monitor public availability and VM resource pressure. Verify provider-originated webhook delivery and replay independently, exercise hosted appointment checkout and rehearse managed database restoration in isolation.

## Earlier milestones

The earlier [main CI run](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49493680981) passed 48 backend tests and all frontend checks on the published Spring Boot 4.2 release. See the [Project Implementation Roadmap](IMPLEMENTATION_ROADMAP.md) for the ten milestones and the [requirements](SRS.md) for acceptance criteria. The dated records below describe the environment and results at each milestone.

## Phase 1 environment verification

On 11 December 2026, the initial design review covered nine project files, relative links, three JSON examples and four Mermaid diagrams. Git correctly classified all 16 excluded and 18 trackable paths in a temporary repository.

The initial Windows 11 checks found Git 2.50.1, Node 22.18.0, npm 10.9.3 and Maven 3.9.16. The shell used Java 26 while Maven selected Java 17. Java 21, the wrapper, Docker and Compose were unavailable at that point. The original [Spring Boot requirements](https://docs.spring.io/spring-boot/3.5/system-requirements.html) and [Vite requirements](https://vite.dev/guide/) informed the toolchain selection.

The infrastructure phase resolved the Java and Docker prerequisites. Payment verification uses separate Test Mode credentials and disposable signed CI fixtures.

## Phase 2 · Project scaffolding and infrastructure

| Check | Verified on 11 December 2026 |
| --- | --- |
| Java and build tools | Temurin JDK and javac 21.0.13.1 after setting the shell session's Java path. Maven Wrapper 3.3.4 uses Maven 3.9.16 on Java 21. Node 22.18.0 with npm 11.5.2 on the host and 10.9.3 in the initial shell. Git 2.50.1.windows.1. |
| Local containers | Docker Engine 29.10.1 and Compose 5.8.1. MySQL 8.4.13 passed an authenticated query. Redis 7.4.7 returned PONG. Both Compose services reported healthy. Port 3307 avoided a local conflict on 3306. |
| Flyway and Spring Boot | Applied V1 to empty Compose and Testcontainers schemas. The local history row marks version 1 successful and the migration created 15 application tables. The Boot-managed Flyway emits a MySQL 8.4 version-support warning. Both real executions succeeded. Hibernate uses schema validation. |
| HTTP and browser | Direct and proxied health, Swagger UI, OpenAPI JSON and the landing page returned HTTP 200. Headless Chrome displayed API connected after a real response, retried successfully and fit a 360 px viewport. |
| Backend checks | Maven Wrapper verify passed with two Testcontainers tests and zero failures or skips. Coverage includes health, documentation, denied routes and database uniqueness for car days and slot claims. |
| Frontend checks | Clean npm ci, ESLint, TypeScript checking and the Vite production build passed. |
| CI | GitHub Actions workflow configured for both projects. Phase 9 CI passed. |

- [x] Initialize Git locally. Add the environment template, localhost-only Compose services and named volumes.
- [x] Add backend feature boundaries, environment profiles, controlled endpoint exposure, exception handling and a baseline migration.
- [x] Add the frontend layout, development API status, npm lockfile and build checks.
- [x] Validate Compose, build and test both projects and document local startup.

## Phase 3 verification · 11 December 2026

The Phase 2 checkpoint is `a42e52e`. Identity and onboarding reuse the V1 users, user_roles and vendors tables. No new migration was required.

| Check | Observed result |
| --- | --- |
| Backend | Java 21 Maven Wrapper verify succeeded from a clean source copy without the developer .env. Eight tests passed with zero failures, errors or skips. Two test signing-key and lifetime configuration. Six use MySQL/Redis Testcontainers, including the two Phase 2 infrastructure tests. |
| Identity and roles | Tests covered customer and pending vendor registration, duplicate and concurrent normalized email registration, input allowlists, hashing, generic login failures, invalid JWTs, owner-scoped profile data, disabled accounts and role changes on an existing token. |
| Frontend | ESLint, TypeScript and the Vite production build passed. Headless Chrome exercised the real API on a disposable stack for registration, login, protected redirects, logout, admin approval, approved vendor login, role-based navigation and access denial. The browser clock was advanced to exercise session expiry. The API separately rejected an expired signed token. |
| Local deployment | The Phase 3 API and Vite proxy returned healthy on ports 8080 and 5173. MySQL and Redis reported healthy. The anonymous profile returned HTTP 401 with a problem body and Bearer challenge. Development OpenAPI lists the identity endpoints and Bearer scheme. |
| Credentials and test data | Private local configuration values were checked against committed and trackable sources without printing them. No matches were found. The browser test project and its database volumes were removed. |

These checks established the authentication and ownership rules used by the catalog.

## Phase 4 verification · 11 December 2026

- Checkpoint a0264d7 captures the approved Phase 3 identity work. V2 adds car metadata and review fields. The V1 baseline remains byte-for-byte identical to the checkpoint.
- Maven Wrapper verify passed with nine tests, zero failures and zero skips. The catalog integration verifies ownership, review transitions, public visibility, filters and pagination, the two-query catalog page, Redis invalidation and fallback, exclusive-end previews, rollback and competing date blocks.
- Frontend lint, TypeScript and production build passed. The fleet, review and Explore Cars pages use the real API.
- The existing local schema upgraded from V1 to V2, and the catalog returned HTTP 200 through Vite.
- Headless Chrome passed vendor onboarding and listing submission, admin approval, guest catalog visibility, mobile details, and the public availability round trip after vendor block and unblock. The disposable browser project and its volumes were removed.
- An optional development payload is available under docs/demo. Load it through the ordinary vendor workflow. Catalog checks now run in CI.

## Phase 5 · Rental bookings

The Phase 4 checkpoint is `586bd72`. V3 adds rental description snapshots. The booking engine reuses the V1 idempotency and inventory keys. Customer hold/history/cancellation, vendor fleet booking views and admin monitoring use real APIs. MySQL serializes inventory writes with Redis offline.

Java 21 Maven verification passed 19 tests with zero failures or skips, including the nine prior tests. The Redis-offline race produced one 201, 99 availability conflicts and three claims. The exact-deadline test materialized EXPIRED and released its claim. Clean npm installation, lint, TypeScript checking and production build succeeded.

Headless Chrome passed the Phase 4 approval, listing and calendar workflow on a disposable Compose stack. Two customers then checked the same range. One reserved it, the other received 409, and the second customer successfully rebooked after cancellation. Vendor and admin status filters opened the cancelled reservation. The disposable containers and volumes were removed.

The [booking verification report](BOOKING_TEST_REPORT.md) gives the repeatable 100-customer test, measured HTTP results and committed database counts.

## Phase 6 · Razorpay Test Mode payments

Phase 5 checkpoint `8764d5c` precedes payment implementation. The backend supports durable checkout orders, authenticated payment lookup, signed webhooks, atomic capture, receipt-based recovery and manual refund review. The frontend adds hosted Checkout, customer payment history, vendor payment status and admin payment reviews.

On 12 December 2026 the final Java 21 Maven verification passed 32 tests with zero failures, errors or skips. The 13 payment tests ran against real MySQL with a test gateway. All 50 signed duplicates returned HTTP 204, producing one payment, one confirmation notice and zero duplicate dates. The 100-customer rental regression still produced one booking and 99 conflicts.

The development database upgraded from V2 to V4. MySQL reported successful Flyway history for V1–V4. The clean frontend dependency install, lint, TypeScript check and production build passed. The [payment test report](PAYMENT_TEST_REPORT.md) records measured concurrency, retry behavior and provider acceptance separately.

On 13 December 2026 a ₹10 rental passed the real Razorpay Test Mode flow in Chrome. The API created a READY order, verified the signed checkout result against Razorpay and returned HTTP 200 PROCESSED. The customer saw CONFIRMED and an applied payment, the vendor saw CAPTURED, and the admin API showed one applied capture for that order. The disposable localhost stack was removed. External delivery to a public HTTPS webhook remains pending.

## Milestone checklist

### Phase 1: Requirements analysis and system architecture

- [x] Inspect the workspace and inventory the tools with local version commands and discovery checks.
- [x] Document scope, decisions, roles, resource ownership, risks and acceptance criteria.
- [x] Design schema, REST contract, booking state transitions and Razorpay event recovery.
- [x] Document the architecture, repository conventions and implementation roadmap.

### Phase 2: Infrastructure and database design

- [x] Verify the Maven Wrapper, frontend build, initial Flyway migration, MySQL, Redis and health endpoint. See the Phase 2 results above.

### Phase 3: Authentication and role-based authorization

- [x] Register/login, hash passwords, verify JWTs and apply current account status/role checks.
- [x] Check role denial, stale permissions, disabled accounts and owner-scoped vendor profile lookup. Bootstrap the initial admin privately in the development profile.

### Phase 4: Vehicle catalog and fleet management

- [x] Approve vendor and car, manage owned listings and prices, and search with filters and exclusive-end dates.
- [x] Verify public visibility, role restrictions and conflicting date blocks.
- [x] Verify that changing a listed rate, vehicle model or pickup location preserves the original booking agreement.

### Phase 5: Concurrency-safe rental booking engine

- [x] Create PENDING holds and vendor blocks through the same car-day key. Test two competing claims, an overlap in the middle of a range and two adjacent ranges on separate DB connections.
- [x] Verify same-key retry, changed-payload conflict, partial-insert rollback and zero stray rows.
- [x] Verify lazy and scheduled expiry, cancellation, completion and rebooking between scans. Race concurrent sweeps with cancellation and replacement.

### Phase 6: Payment integration and transaction management

- [x] Create a Test Mode order once per booking, verify the raw webhook body and commit a replayable inbox record.
- [x] Exercise altered body, missing signature, wrong amount/currency/order, authorized-only, duplicate IDs and distinct events for one payment.
- [x] Exercise capture across checkout timeout, event before order mapping, late/second capture and expiry/cancellation racing a capture. Inspect applied payments, released claims and refund cases.
- [x] Verify a hosted Test Mode payment through DriveHub and check the customer, vendor and admin results.
- [ ] Record one end-to-end Test Mode capture through a reachable webhook after the browser tab closes.

### Phase 7: Service appointment booking

Phase 6 checkpoint `743b9ef`. Flyway V5 adds the service catalog and slot and booking snapshot fields. The existing payment, history and reconciliation paths now cover both booking kinds. External Razorpay webhook delivery remains pending for final integration.

- [x] Provide public service search, IST slot selection, vendor catalog and scheduling, and admin monitoring.
- [x] Verify signed service capture replay, late payments, safe replacement and completion permissions.
- [x] Run Maven verification with 39 passing tests and zero skips. The 50-customer service race produced one creation, 49 conflicts and one valid claim. Clean frontend installation, lint, typecheck and build passed. See the [test report](SERVICE_BOOKING_TEST_REPORT.md).

- [x] Verify vendor publication, mobile reservation through Pay Now, vendor and admin visibility, cancellation and rental detail in Chrome on a disposable stack. No external service payment was attempted.
- [x] Publish non-overlapping vendor slots and apply the shared payment/lifecycle rules.
- [x] With independent MySQL connections, show one winner per slot and successful rebooking after release.

### Phase 8: Reviews, notifications, analytics and UI improvements

Phase 7 checkpoint `1167b0b`. The owner reported a successful regular V4–V5 upgrade and an actual Test Mode rental capture of ₹7,499.64 on 13 December 2026. See [Phase 8 evidence](PHASE8_TEST_REPORT.md) for the redacted manual journey and separate automated results.

- [x] Verify 46 backend tests including V5–V6 upgrade, approval recovery, concurrent reviews, inbox, analytics and Redis outage. Rerun rental, appointment and webhook contention tests.
- [x] Verify clean npm install, lint, typecheck, production build and desktop/mobile Chrome journeys. npm audit changed from 10 findings to zero.
- [x] Keep credentials ignored, preserve regular development records and prepare for release verification.

- [x] Complete customer registration/login, vendor application, search, checkout, authoritative status, cancellations and review screens.
- [x] Complete vendor inventory, calendar, booking and revenue screens and admin approvals, payments, moderation and dashboard.
- [ ] Test keyboard access, narrow screens, empty results, validation, conflicts and checkout recovery after login.

#### Reviews, caching, rate limiting and notifications

- [x] Enforce one review per completed booking, moderate visibility and show one in-app notice per transition.
- [x] Cache public filter options, enforce rate limits and prove that loss of Redis cannot double-book inventory.

### Phase 9: System verification, documentation and GitHub publication

13 December 2026 · Phase 8 checkpoint 1293fc9. [Final verification](FINAL_TEST_REPORT.md) records the regular V6 migration, isolated hosted service payment, security review, local CI-equivalent checks, screenshots and four-container rehearsal. [Deployment](DEPLOYMENT.md) covers the pending external webhook procedure.

- [x] Verify an actual Razorpay Test Mode service payment.
- [ ] Verify external signed webhook delivery with the checkout tab closed.
- [x] Repeat dependency security audit and review ESLint support.
- [x] Review Flyway 11.7.2 compatibility warning for MySQL 8.4.
- [x] Verify local role flows, desktop, tablet and mobile layouts, and basic keyboard navigation. See the final report for scope.
- [ ] Complete independent accessibility and exhaustive interaction checks for the hosted demo.
- [x] Resolved the three Spring advisory matches locally in Phase 10A with Boot 4.2.0 and Framework 7.1.0.
- [x] Published the approved Phase 9 source to [GitHub](https://github.com/Kamal-Raj-A/DriveHub) at bb1ee37 after replacing personal email attribution.
- [x] Verified [Phase 9 CI](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49131631946) with 46 passing tests and a successful frontend job.
- [x] Prepare local deployment, security and demonstration documentation.
- [x] Audit the 149-file release tree, Git history, frontend bundle and 13 screenshots. The only historical alert was an empty template assignment. See the [release audit](FINAL_TEST_REPORT.md#release-audit-scope).
- [x] Run JUnit 5/Mockito and MySQL 8.4 Testcontainers through the wrapper, including migrations, bounded list queries and contention.
- [x] Run frontend lint/typecheck/build and validate Compose startup, persistent storage and environment-based configuration.
- [x] Prepare the pinned GitHub Actions workflow and document local launch, verification and recovery. Phase 9 CI passed.
- [x] Demonstrate each role using application-created records. Rehearse the booking race, replay and late capture with redacted evidence.

### Phase 10: Security remediation and cloud deployment preparation

#### Phase 10A · 14 December 2026

- [x] [Migration and verification report](PHASE10A_REPORT.md). Java 21, Boot 4.2.0, 48 passing tests, successful frontend checks, OSV 3 → 0 and npm 0.
- [x] Verified V6 upgrade from the Phase 9 image, fresh AMD64 loopback stack and one-time operator grant. Both temporary stacks stopped, volumes retained.
- [x] Built all four ARM64 images. Trivy found no high or critical OS matches across the eight final platform images.
- [x] [Private deployment and recovery plan](CLOUD_DEPLOYMENT.md). No public ingress or cloud provisioning during this milestone.
- [ ] Obtain approval before provisioning. Verify the complete stack on native ARM, rehearse restore, review edge security and test provider delivery separately.

#### Deployment preparation · 15 December 2026

- [x] Published Phase 10A and fast-forwarded main to [bd253cc](https://github.com/Kamal-Raj-A/DriveHub/commit/bd253ccad5281408c09d133a6a9be8fe61d7a797). [Main CI](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49493680981) passed 48 backend tests with no skips, errors or failures. Frontend installation, lint, typecheck and build passed.
- [x] Updated the [provider-independent VM guide](CLOUD_DEPLOYMENT.md). This planning milestone covered CI and private deployment preparation.
- [x] GitHub Student Developer Pack approval was reported on 14 December 2026.
- [x] Student Pack benefits obtained. [Azure for Students](CLOUD_DEPLOYMENT.md#azure-for-students-estimate--18-december-2026) was selected for the hosted demo.
- [x] Owner confirmed Azure for Students activation, USD 100 credits and USD 10 monthly alerts. Check quotas and spending protection before changing resources.

#### Local release review · 15 December 2026

- [x] Verified 52 tests on Java 21 with Maven Wrapper and isolated Testcontainers. All 48 baseline tests and four new regressions passed with zero failures, errors or skips. New coverage checks the cross-peer login quota, oversized DTO rejection, signed webhook field types and the published service count after vendor role revocation. The existing registration race now checks log privacy.
- [x] Confirmed one booking and 99 conflicts for 100 rental requests, one booking and 49 conflicts for 50 service requests, and one applied payment and confirmation notice for 50 signed deliveries. These single-process checks used disposable MySQL and provider fixtures.
- [x] Passed ESLint, TypeScript and the production build. Chrome with intercepted API fixtures checked post-registration login recovery, the upcoming filter, stale quote removal, checkout errors and dashboard widths of 375 and 1280 pixels.
- [x] Matched the API guide against 68 controller method and path combinations. Validated both Compose configurations without changing services. The six migrations and deployment definitions are unchanged.
- [x] OSV returned no matches for 133 runtime coordinates. Full and production npm audits reported zero findings. Trivy found no high or critical OS matches on the eight cached Phase 10A AMD64 and ARM64 images.
- [x] Baseline published after CI. Hosted results are recorded under Phase 10B.

#### Runtime verification · 18 December 2026

- [x] Preserved the 14 reviewed fixes, all six migration files and the complete application test suite. Only the backend runtime packaging and documentation changed.
- [x] Maven verify passed 52 tests with zero failures, errors or skips. Surefire reported a fork still waiting for shutdown hooks 30 seconds after exit was requested. Maven finished successfully. Watch teardown on CI. The rental and service races returned 1/100 and 1/50 successful claims with 99 and 49 conflicts. Fifty signed deliveries gave one inbox row, applied payment and confirmation notice.
- [x] Clean npm installation, ESLint, typecheck and production build passed. Gitleaks found no matches in the isolated build output. See the [runtime comparison](SECURITY.md#current-dependency-assessment) for scan scope and remaining risk.
- [x] The loopback-only AMD64 Compose test used isolated credentials, networks and volumes. All four containers reported healthy. Checked login, pending vendor denial, approval, customer/vendor/admin access and concurrent rental and service requests through Nginx. Each five-way race produced one hold. An invalid webhook signature returned 401. A signed authorization event and replay returned 204 twice with one inbox record. Repeated both races on the final AMD64 image with fresh dates. Oversized API and webhook requests returned 413. Sign-in and payment verification quotas returned 429.
- [x] Container recreation preserved six applied migrations, three synthetic users, two bookings, two car days, one slot claim and the inbox row. All roles regained access after restart. Redis returned PONG and retained an expiring test key across a separate restart.
- [x] The final AMD64 and emulated ARM64 images ran Temurin 21.0.13.1+2 as UID 10001. Both default JVM trust managers validated a captured public Razorpay certificate chain offline and converted Kolkata midnight to the expected UTC instant. The ARM64 health command accepted UP and rejected DOWN on an HTTP 200 loopback fixture. These checks did not exercise provider delivery or a native ARM host.
- [x] Owner acknowledged ARM64 residual findings for source publication. Published add25b8 with 52 passing backend tests and frontend checks. AMD64 remains the intended deployment target.

## Phase 10A.2 · Local enhancements

- [x] A–D · 500adb0 added V7, OTP, password recovery, JWT revocation, Mailpit, support and Test Mode configuration feedback.
- [x] E–F · 7e1b51a added V8–V9, workshop quotation acceptance, test PDF receipts and simulated refunds.
- [x] G · 61/61 backend tests including the three contention experiments. Clean frontend installation, lint, TypeScript, build and dependency checks passed. V6 demo data upgraded in an isolated copy.
- [x] H · Corrected form submit buttons, digit entry, mobile wrapping and sign-in confirmation. Verified all three roles with Chrome, Mailpit capture, test receipt download, cancellation and simulated completion. Five isolated services healthy. See the [verification record](PHASE10A2_TEST_REPORT.md).
- [x] Owner review, Test Mode rental checkout, publication and branch CI completed in subsequent milestones.

## Transactional email · local review

- [x] Preserved 53bafd2 before mail changes. Added explicit MAILPIT and SMTP modes, authenticated STARTTLS, HTML and text alternatives and after-commit notices. No schema changes. See [setup and safeguards](AUTHENTICATION_RECOVERY.md#private-gmail-setup).
- [x] Maven verify passed 68 tests including 61 previous tests and seven additions. An additional Mailpit sender-default case was added after the full run. All four MailDeliveryTest cases then passed a targeted verify, for 69 distinct passing tests across the two runs.
- [x] Verified rental and service contention (1/100 and 1/50 successful). Fifty signed event deliveries resulted in one payment and one confirmation. Verified cancellation and capture replay against a mock sender. Transport failure tests used doubles.
- [x] Infrastructure tests delivered multipart messages to disposable Mailpit and covered customer, vendor and administrator recovery. ESLint, TypeScript, production build, AMD64 application images and Compose validation passed.
- [x] Five isolated services healthy. Chrome verified registration, masked recipient, disabled resend during cooldown, backspace, arrow keys, invalid and pasted codes, verification, reset and sign-in. Checked 1366, 390 and 360 pixel layouts. Four messages were accepted by the local catcher during this browser flow.
- [x] [Restricted Gmail review](PHASE10A2_TEST_REPORT.md#restricted-gmail-delivery) confirmed actual inbox receipt during password recovery. Gmail accepted one reset-link message and one reset confirmation. The backend retained the single-recipient restriction.
- [x] Targeted verification passed 57/57 tests, including vendor decision replay in Mailpit and recipient and amount checks for custom quotations and service confirmations with a mock sender.
- [x] Registration OTP receipt confirmed with a second controlled inbox.
- [ ] Verify delivery of individual business messages in controlled hosted inboxes.

## Phase 10A.3 · Local release preparation

- [x] Preserved the restricted Gmail review at 10d8e79. Added generic registration responses and [shared SMTP limits](SECURITY.md#outbound-mail-limits). No UI or database changes in this step.
- [x] [Local regression and release checks](PHASE10A3_TEST_REPORT.md) passed 73 backend tests and frontend checks. Rebuilt the stale MySQL package layer and rescanned the AMD64 deployment images.
- [x] Enabled multi-user Gmail delivery on the isolated loopback review backend. Mailpit remains available for isolated tests. The previous Gmail recovery inbox confirmation is separate evidence.
- [x] Prepared the [Azure cost comparison and portal procedure](AZURE_READINESS.md). No cloud resources created.
- [x] Owner confirmed second-address Gmail registration OTP receipt and completed verification.
- [x] Publication and remote CI completed with the downloadable demo release.


## Downloadable demo

- [x] Added a dedicated local Compose project, generated secrets, synthetic fixtures, a browser preview and a [clean installation check](DEMO_INSTALLATION.md).
- [x] Approved commit published after [feature CI](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/50587482821). Public installation passed with a new database and isolated volumes.
