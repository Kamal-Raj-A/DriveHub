# Project Implementation Roadmap

DriveHub’s milestones follow the dependencies between identity, inventory and payments. A rental and a service appointment use different inventory constraints, but both rely on the same payment and reconciliation rules.

| Phase | Engineering objective | Verification |
| --- | --- | --- |
| **Phase 1: Requirements analysis and system architecture** | Define actors, business rules and module boundaries. | [Requirements](SRS.md) and [architecture](ARCHITECTURE.md) trace reservation, expiry and payment decisions. |
| **Phase 2: Infrastructure and database design** | Connect the Java API and React client to MySQL and Redis. Version the schema with Flyway. | [Database design](DATABASE_DESIGN.md) documents foreign keys, uniqueness guarantees and migration history. |
| **Phase 3: Authentication and role-based authorization** | Authenticate users with JWTs and enforce ownership and roles on the server. | [Access checks](PROGRESS.md#phase-3-verification--11-december-2026) cover a disabled account and role changes during an active session. |
| **Phase 4: Vehicle catalog and fleet management** | Give vendors control of pricing and maintenance dates. Gate public listings on approval. | [Catalog checks](PROGRESS.md#phase-4-verification--11-december-2026) cover vendor isolation, search and date availability. |
| **Phase 5: Concurrency-safe rental booking engine** | Lock each car, claim rental dates with an exclusive return date and expire unpaid holds after 15 minutes. | [Rental tests](BOOKING_TEST_REPORT.md) cover overlaps, adjacent bookings, retries and rollback. |
| **Phase 6: Payment integration and transaction management** | Create Razorpay Test Mode orders server-side. Verify capture evidence, deduplicate events and reconcile late payments. | [Payment tests](PAYMENT_TEST_REPORT.md) cover repeated deliveries, ambiguous orders and cancellation races. |
| **Phase 7: Service appointment booking** | Publish a single service bay’s schedule and reserve slots through the shared payment lifecycle. | [Service tests](SERVICE_BOOKING_TEST_REPORT.md) cover competing customers and rebooking after release. |
| **Phase 8: Reviews, notifications, analytics and UI improvements** | Add moderated reviews, an in-app inbox, role-specific dashboards, Redis caching and request limits. | [Marketplace tests](PHASE8_TEST_REPORT.md) cover duplicate submissions, analytics and Redis outages. |
| **Phase 9: System verification, documentation and GitHub publication** | Exercise role workflows, measure contention and publish the source with CI. | [Release evidence](FINAL_TEST_REPORT.md) includes browser checks and hosted Test Mode payments. [Phase 9 CI](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49131631946) passed 46 backend tests. |
| **Phase 10: Security remediation and cloud deployment preparation** | Migrate to Spring Boot 4.2, address the three Spring advisories and prepare a portable deployment. | [Phase 10A evidence](PHASE10A_REPORT.md) covers both image architectures. [Main CI](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49493680981) passed 48 tests and frontend checks. |

## Deployment readiness

Phase 10A is published. The [cloud deployment guide](CLOUD_DEPLOYMENT.md) covers private setup, administrator initialization, updates and rollback. The [Azure demo](AZURE_DEMO.md) now runs on a Linux VM with managed MySQL. Backup restoration and independent verification of external webhook delivery remain open. Track these separately from implemented features in the [progress record](PROGRESS.md).

## Engineering risks and controls

| Risk | Control |
| --- | --- |
| Toolchain drift | Pin Java 21, the Maven Wrapper and Node dependencies. Verify mapper generation, OpenAPI and migrations on every framework update. |
| Database differences | Run independent transactions against [MySQL in Testcontainers](https://java.testcontainers.org/supported_docker_environment/). Check both fresh and existing schemas. |
| Delayed provider events | Use signed fixtures in CI and verify hosted Test Mode checkout separately from [external webhook delivery](https://razorpay.com/docs/webhooks/validate-test/). |
| Busy inventory, retries and abandoned holds | Keep transactions short and acquire locks in a fixed order. Exercise contention, scheduler downtime, exact expiry and retries. Measure before adding Redis locks. |
| Money captured during local failure | Persist the checkout intent before the remote call. Reconcile ambiguous orders by receipt. Retain verified deferred events. Surface unapplied captures and refunds to admins. |

For a demonstration, compare competing requests with the winning inventory rows. Replay a signed event and inspect the single financial effect. Then show how a late payment enters reconciliation. See the [demo guide](DEMO_GUIDE.md).

### Phase 10A.2 · Customer experience

Extend account security and support, connect custom quotations to existing service inventory, and provide Test Mode receipts and simulated refund tracking. See [local regression and review](PHASE10A2_TEST_REPORT.md).

### Phase 10B · Hosted demonstration

[Release CI](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/50587893811) passed 73 backend tests and frontend checks. The [deployment report](PHASE10B_DEPLOYMENT_REPORT.md) records HTTPS access, verified customer email, vendor and listing approval, and a confirmed rental through Razorpay Test Mode.
