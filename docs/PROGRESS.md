# Development progress

**11 December 2026 · Phase 1 design complete.** The workspace was empty at inspection, including hidden entries. It had no project-level `.git` directory or Maven Wrapper. The deliverables in this phase are Markdown documentation and `.gitignore`. This section preserves the original inspection. The Phase 2 section records the updated environment and implementation evidence.

Phase 1 verification covered the nine-file inventory, relative document links, three JSON examples and four Mermaid source blocks. Git checked 34 representative paths in an isolated temporary repository. All 16 expected exclusions and all 18 expected trackable paths matched.

## Phase 1 environment verification

Checks ran in PowerShell on Windows 11. A version on PATH establishes that the command is callable. Docker-based testing also needs a responding server.

| Check | Observed | Consequence |
| --- | --- | --- |
| `java -version` and `javac -version` | Oracle Java 26 and javac 26. Standard JDK locations checked contained JDK 17 and 26. JDK 21 was not found there. | Select a Java 21 JDK for shell, IDE and build. The documented Boot 3.5.16 compatibility range ends at Java 25. [Spring Boot requirements](https://docs.spring.io/spring-boot/3.5/system-requirements.html) |
| `mvn -version` | Maven 3.9.16 uses Oracle Java 17.0.17. It also printed an access-denied warning in this restricted shell. Project wrapper absent. | Maven itself is available. Its current compiler cannot build a Java 21 project. Select JDK 21, then add a pinned wrapper in the approved scaffold. |
| `node --version` | v22.18.0 | Meets the current Vite Node 22.12+ requirement. Pin a compatible Vite version and commit the npm lockfile. [Vite requirements](https://vite.dev/guide/) |
| `npm --version` and `npm.cmd --version` | Both reported 10.9.3. The PowerShell launcher warned about access to the user-level npm location. `npm.cmd` returned cleanly. | Use `npm.cmd` in this shell. Dependency installation and the frontend build remain untested. |
| `git --version` | 2.50.1.windows.1. No `.git` in the project root. | Git is available. No repository initialization is needed for the design review. |
| Docker CLI and Engine | The CLI was absent from PATH and the standard Desktop CLI locations checked. No standard Windows Docker service was visible. | Engine connectivity is unverified. Local Compose startup and MySQL Testcontainers runs are blocked from this shell. |
| Docker Compose | The `docker compose` command was unavailable. Standalone `docker-compose` was also absent from PATH. | Verify the Compose v2 plugin once a Docker CLI/engine is available. |
| MySQL 8.4, Redis and Razorpay | The design uses containers for both data stores. No service connection, gateway account, secret or webhook endpoint was tested. | Verify containers during scaffolding. Arrange an approved Test Mode endpoint before the payment milestone. |

### Prerequisites identified during Phase 1

1. Select an available JDK 21 or obtain approval to provision one. Verify `java -version`, `javac -version` and `mvn -version` all identify Java 21. Once the wrapper exists, verify `.\mvnw.cmd -version` from `backend/`.
2. Make an approved Docker-capable environment available. Use `docker version` to verify both client and server and `docker compose version` to verify Compose v2. Then exercise a clean MySQL migration and Redis ping during the approved scaffold.
3. For the payment phase, arrange Test Mode key material privately and a Razorpay-reachable HTTPS webhook URL. CI should use independently signed disposable fixtures. Record the real test-mode checkout/delivery separately.

## Phase 2 · Project scaffolding and infrastructure

| Check | Verified on 11 December 2026 |
| --- | --- |
| Java and build tools | Temurin JDK and javac 21.0.13.1 after setting the shell session's Java path. Maven Wrapper 3.3.4 uses Maven 3.9.16 on Java 21. Node 22.18.0 with npm 11.5.2 on the unrestricted host and 10.9.3 in the restricted shell. Git 2.50.1.windows.1. |
| Local containers | Docker Engine 29.10.1 and Compose 5.8.1. MySQL 8.4.13 passed an authenticated query. Redis 7.4.7 returned PONG. Both Compose services reported healthy. Existing software was listening on 3306, so the ignored local environment file uses 3307. Redis uses 6379. |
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

The local Phase 2 checkpoint is `077a5c1`. Identity and onboarding reuse the V1 users, user_roles and vendors tables. No new migration was required.

| Check | Observed result |
| --- | --- |
| Backend | Java 21 Maven Wrapper verify succeeded from a clean source copy without the developer .env. Eight tests passed with zero failures, errors or skips. Two test signing-key and lifetime configuration. Six use MySQL/Redis Testcontainers, including the two Phase 2 infrastructure tests. |
| Identity and roles | Tests covered customer and pending vendor registration, duplicate and concurrent normalized email registration, input allowlists, hashing, generic login failures, invalid JWTs, owner-scoped profile data, disabled accounts and role changes on an existing token. |
| Frontend | ESLint, TypeScript and the Vite production build passed. Headless Chrome exercised the real API on a disposable stack for registration, login, protected redirects, logout, admin approval, approved vendor login, role-based navigation and access denial. The browser clock was advanced to exercise session expiry. The API separately rejected an expired signed token. |
| Local deployment | The Phase 3 API and Vite proxy returned healthy on ports 8080 and 5173. MySQL and Redis reported healthy. The anonymous profile returned HTTP 401 with a problem body and Bearer challenge. Development OpenAPI lists the identity endpoints and Bearer scheme. |
| Credentials and test data | Private local configuration values were checked against committed and trackable sources without printing them. No matches were found. The browser test project and its database volumes were removed. |

Local acceptance is complete. Remote CI execution is pending. The next approved implementation phase can build the car catalog and vendor inventory on these identity boundaries.

## Phase 4 verification · 11 December 2026

- Checkpoint d6e8f2f captures the approved Phase 3 identity work. V2 adds car metadata and review fields. The V1 baseline remains byte-for-byte identical to the checkpoint.
- Maven Wrapper verify passed with nine tests, zero failures and zero skips. The catalog integration verifies ownership, review transitions, public visibility, filters and pagination, the two-query catalog page, Redis invalidation and fallback, exclusive-end previews, rollback and competing date blocks.
- Frontend lint, TypeScript and production build passed. The fleet, review and Explore Cars pages use the real API.
- The existing local schema upgraded from V1 to V2, and the catalog returned HTTP 200 through Vite.
- Headless Chrome passed vendor onboarding and listing submission, admin approval, guest catalog visibility, mobile details, and the public availability round trip after vendor block and unblock. The disposable browser project and its volumes were removed.
- An optional development payload is available under docs/demo. Load it through the ordinary vendor workflow. Local verification is complete, and remote CI execution is pending.

## Phase 5 · Rental bookings

The local Phase 4 checkpoint is `ba73351`. V3 adds rental description snapshots. The booking engine reuses the V1 idempotency and inventory keys. Customer hold/history/cancellation, vendor fleet booking views and admin monitoring use real APIs. MySQL serializes inventory writes with Redis offline.

Java 21 Maven verification passed 19 tests with zero failures or skips, including the nine prior tests. The Redis-offline race produced one 201, 99 availability conflicts and three claims. The exact-deadline test materialized EXPIRED and released its claim. Clean npm installation, lint, TypeScript checking and production build succeeded.

Headless Chrome passed the Phase 4 approval, listing and calendar workflow on a disposable Compose stack. Two customers then checked the same range. One reserved it, the other received 409, and the second customer successfully rebooked after cancellation. Vendor and admin status filters opened the cancelled reservation. The disposable containers and volumes were removed.

The [booking verification report](BOOKING_TEST_REPORT.md) gives the repeatable 100-customer test, measured HTTP results and committed database counts.

## Phase 6 · Razorpay Test Mode payments

Phase 5 checkpoint `68949ba` precedes payment implementation. The backend supports durable checkout orders, authenticated payment lookup, signed webhooks, atomic capture, receipt-based recovery and manual refund review. The frontend adds hosted Checkout, customer payment history, vendor payment status and admin payment reviews.

On 12 December 2026 the final Java 21 Maven verification passed 32 tests with zero failures, errors or skips. The 13 payment tests ran against real MySQL with a test gateway. All 50 signed duplicates returned HTTP 204, producing one payment, one confirmation notice and zero duplicate dates. The 100-customer rental regression still produced one booking and 99 conflicts.

The developer database upgraded from V2 to V4. MySQL reports successful Flyway history for V1–V4. The clean frontend dependency install, lint, TypeScript check and production build passed. The [payment test report](PAYMENT_TEST_REPORT.md) records measured concurrency, retry behavior and provider acceptance separately.

On 13 December 2026 a ₹10 rental passed the real Razorpay Test Mode flow in Chrome. The API created a READY order, verified the signed checkout result against Razorpay and returned HTTP 200 PROCESSED. The customer saw CONFIRMED and an applied payment, the vendor saw CAPTURED, and the admin API showed one applied capture for that order. The disposable localhost stack was removed. External delivery to a public HTTPS webhook remains pending.

## Development checklist

### 1 · Architecture and project foundation

- [x] Inspect the workspace and inventory the tools with local version commands and discovery checks.
- [x] Document scope, decisions, roles, resource ownership, risks and acceptance criteria.
- [x] Design schema, REST contract, booking state transitions and Razorpay event recovery.
- [x] Add persistent engineering instructions, overview, ignore rules and a seven-day delivery plan.

### 3 · Authentication and authorization

- [x] Register/login, hash passwords, verify JWTs and apply current account status/role checks.
- [x] Check role denial, stale permissions, disabled accounts and owner-scoped vendor profile lookup. Bootstrap the initial admin privately in the development profile.

### 4 · Catalog and vendor management

- [x] Approve vendor and car, manage owned listings and prices, and search with filters and exclusive-end dates.
- [x] Verify public visibility, role restrictions and conflicting date blocks.
- [x] Verify that changing a listed rate, vehicle model or pickup location preserves the original booking agreement.

### 5 · Concurrency-safe rental bookings

- [x] Create PENDING holds and vendor blocks through the same car-day key. Test two competing claims, an overlap in the middle of a range and two adjacent ranges on separate DB connections.
- [x] Verify same-key retry, changed-payload conflict, partial-insert rollback and zero stray rows.
- [x] Verify lazy and scheduled expiry, cancellation, completion and rebooking between scans. Race concurrent sweeps with cancellation and replacement.

### 6 · Razorpay payments

- [x] Create a Test Mode order once per booking, verify the raw webhook body and commit a replayable inbox record.
- [x] Exercise altered body, missing signature, wrong amount/currency/order, authorized-only, duplicate IDs and distinct events for one payment.
- [x] Exercise capture across checkout timeout, event before order mapping, late/second capture and expiry/cancellation racing a capture. Inspect applied payments, released claims and refund cases.
- [x] Verify a hosted Test Mode payment through DriveHub and check the customer, vendor and admin results.
- [ ] Record one end-to-end Test Mode capture through a reachable webhook after the browser tab closes.

### 7 · Service-slot bookings

Local Phase 6 checkpoint `61c4d0a`. Flyway V5 adds the service catalog and slot and booking snapshot fields. The existing payment, history and reconciliation paths now cover both booking kinds. External Razorpay webhook delivery remains pending for final integration.

- [x] Provide public service search, IST slot selection, vendor catalog and scheduling, and admin monitoring.
- [x] Verify signed service capture replay, late payments, safe replacement and completion permissions.
- [x] Run Maven verification with 39 passing tests and zero skips. The 50-customer service race produced one creation, 49 conflicts and one valid claim. Clean frontend installation, lint, typecheck and build passed. See the [test report](SERVICE_BOOKING_TEST_REPORT.md).

- [x] Verify vendor publication, mobile reservation through Pay Now, vendor and admin visibility, cancellation and rental detail in Chrome on a disposable stack. No external service payment was attempted.
- [x] Publish non-overlapping vendor slots and apply the shared payment/lifecycle rules.
- [x] With independent MySQL connections, show one winner per slot and successful rebooking after release.

### 8 · Marketplace, dashboards and security

Phase 7 checkpoint `1f23895`. The owner reported a successful regular V4–V5 upgrade and an actual Test Mode rental capture of ₹7,499.64 on 13 December 2026. See [Phase 8 evidence](PHASE8_TEST_REPORT.md) for the redacted manual journey and separate automated results.

- [x] Verify 46 backend tests including V5–V6 upgrade, approval recovery, concurrent reviews, inbox, analytics and Redis outage. Rerun rental, appointment and webhook contention tests.
- [x] Verify clean npm install, lint, typecheck, production build and desktop/mobile Chrome journeys. npm audit changed from 10 findings to zero.
- [x] Keep credentials ignored, preserve regular development records and defer publication.

- [x] Complete customer registration/login, vendor application, search, checkout, authoritative status, cancellations and review screens.
- [x] Complete vendor inventory, calendar, booking and earnings screens and admin approvals, payments, moderation and dashboard.
- [ ] Test keyboard access, narrow screens, empty results, validation, conflicts and checkout recovery after login.

#### Reviews, caching, rate limiting and notifications

- [x] Enforce one review per completed booking, moderate visibility and show one in-app notice per transition.
- [x] Cache public filter options, enforce rate limits and prove that loss of Redis cannot double-book inventory.

### 9 · Final verification, delivery and documentation

13 December 2026 · Phase 8 checkpoint 606fc9c. [Final verification](FINAL_TEST_REPORT.md) records the regular V6 migration, isolated hosted service payment, security review, local CI-equivalent checks, screenshots and four-container rehearsal. [Deployment](DEPLOYMENT.md) covers the pending external webhook procedure. The approved Phase 9 release is published. Its rewritten Phase 8 parent is 1293fc9.

- [x] Verify an actual Razorpay Test Mode service payment.
- [ ] Verify external signed webhook delivery with the checkout tab closed.
- [x] Repeat dependency security audit and review ESLint support.
- [x] Review Flyway 11.7.2 compatibility warning for MySQL 8.4.
- [x] Verify local role flows, desktop, tablet and mobile layouts, and basic keyboard navigation. See the final report for scope.
- [ ] Complete independent accessibility and exhaustive interaction checks before public deployment.
- [x] Resolved the three Spring advisory matches locally in Phase 10A with Boot 4.2.0 and Framework 7.1.0.
- [x] Published the approved Phase 9 source to [GitHub](https://github.com/Kamal-Raj-A/DriveHub) at bb1ee37 after replacing personal email attribution.
- [x] Verified [Phase 9 CI](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49131631946) with 46 passing tests and a successful frontend job.
- [x] Prepare local deployment, security and demonstration documentation.
- [x] Audit the 149-file release tree, Git history, frontend bundle and 13 screenshots. The only historical alert was an empty template assignment. See the [release audit](FINAL_TEST_REPORT.md#release-audit-scope).
- [x] Run JUnit 5/Mockito and MySQL 8.4 Testcontainers through the wrapper, including migrations, bounded list queries and contention.
- [x] Run frontend lint/typecheck/build and validate Compose startup, persistent storage and environment-based configuration.
- [x] Prepare the pinned GitHub Actions workflow and document local launch, verification and recovery. Phase 9 CI passed.
- [x] Demonstrate each role using application-created records. Rehearse the booking race, replay and late capture with redacted evidence.

Record the date, command or scenario, observed result and any open issue when checking an implementation item. The [seven-day plan](IMPLEMENTATION_PLAN.md) sets the order and the [requirements](SRS.md) define acceptance.

### 10A · Local readiness · 14 December 2026

- [x] [Migration and verification report](PHASE10A_REPORT.md). Java 21, Boot 4.2.0, 48 passing tests, successful frontend checks, OSV 3 → 0 and npm 0.
- [x] Verified V6 upgrade from the Phase 9 image, fresh AMD64 loopback stack and one-time operator grant. Both temporary stacks stopped, volumes retained.
- [x] Built all four ARM64 images. Trivy found no high or critical OS matches across the eight final platform images.
- [x] [Private deployment and recovery plan](CLOUD_DEPLOYMENT.md). No public ingress or cloud provisioning.
- [ ] Obtain approval before provisioning. Verify the complete stack on native ARM, rehearse restore, review edge security and test provider delivery separately.

### Deployment preparation · 15 December 2026

- [x] Published Phase 10A and fast-forwarded main to [bd253cc](https://github.com/Kamal-Raj-A/DriveHub/commit/bd253ccad5281408c09d133a6a9be8fe61d7a797). [Main CI](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49493680981) passed 48 backend tests with no skips, errors or failures. Frontend installation, lint, typecheck and build passed.
- [x] Updated the [provider-independent VM guide](CLOUD_DEPLOYMENT.md). GitHub Actions runs CI only. No public application deployment has started.
- [x] Owner reported GitHub Student Developer Pack approval on 14 December 2026.
- [ ] Benefits activation is expected on 17 December 2026, pending confirmation. Check the dashboard before relying on any offer.
- [ ] Provider selection is pending. No credit card or paid hosting plan is available. Oracle signup was blocked by card verification and Azure verification remains unresolved. Compare only offers with feasible verification, sufficient resources and no payment obligation. Request approval before provisioning.
