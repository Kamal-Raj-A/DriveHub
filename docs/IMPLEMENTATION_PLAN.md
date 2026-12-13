# Seven-day implementation plan

Budget about six focused hours a day for one developer. Start the clock with Phase 1. The estimates assume access to Java 21, a working Docker runtime and a Razorpay Test Mode account. Keep the last half of day seven for defects and the review rehearsal. Advance beyond Phase 1 with the project owner's approval.

| Day | Phase and work | Demonstrable exit condition |
| --- | --- | --- |
| 1 | **1–2 · Design and scaffold.** Inspect the environment and agree on policies, schema and REST boundaries. After approval for implementation, align the JDK, verify Docker, scaffold the Maven Wrapper/API and Vite client, pin dependencies, and add MySQL/Redis Compose and a Flyway smoke migration. | Verify a clean migration against MySQL 8.4, a real health response in the browser and a client build on the pinned toolchain. |
| 2 | **3–4 · Identity and catalog.** Build registration, login, principal checks, secure admin bootstrap, vendor approval, listing approval, price and public search. Add focused ownership tests and create demo records through the APIs. | An approved car appears in search. Another vendor cannot edit it. A disabled user loses access with an existing token. |
| 3 | **5 · Booking.** Implement one inventory transaction, per-day claims, vendor blocks, price snapshots, idempotent creates, cancellation, expiry and completion. Use two real DB connections and synchronise request starts. | One overlapping request wins, adjacent rentals both succeed and rollback leaves no stray days. An expired hold can be rebooked before the next cleanup tick. |
| 4 | **6 · Payments.** Create server orders, integrate Razorpay Checkout in Test Mode, add the signed webhook inbox, capture guards, deferred replay and manual reconciliation. Test against isolated gateway fixtures, then exercise one real test-mode delivery to the approved HTTPS endpoint. | The browser can close after paying. A verified capture confirms once. Duplicate, late and mismatched events each have an inspectable outcome. |
| 5 | **7–8 · Service slots and customer UI.** Publish one-bay slots, share the booking/payment lifecycle and test duplicate slot claims. Connect registration/login, search, availability, checkout, booking status and cancellation to the API. | Two customers contend for one slot. The winner sees its authoritative payment state after a refresh. A rental completes the same journey. |
| 6 | **8–9 · Vendor/admin UI and support features.** Use simple forms and paginated tables for approvals, inventory, bookings, earnings and cases. Add reviews/moderation, in-app notifications, Redis filter caching and rate limiting. Use one Recharts summary backed by the dashboard API. | Demonstrate each role with separate accounts. A completed booking can be reviewed once. A hidden review disappears, a repeated event produces one notification and a throttled request reports its retry delay. |
| 7 | **10 · Verification and handover.** Finish the Docker build, health checks, GitHub Actions definition and setup/recovery guide. Run tests, rehearse startup on empty volumes, verify mobile flows and collect review evidence. Reserve roughly three hours for fixes. | Clean wrapper and frontend checks, reproducible startup, migrations and verified test-payment evidence. Record outstanding issues and actual CI status. A remote push or deployment requires owner approval. |

Use a Docker-capable Linux CI runner with Java 21 and the pinned Node 22 version. Run `./mvnw verify` in `backend/` and `npm ci`, lint, typecheck and build in `frontend/`. Use isolated payment fixtures in CI.

On day five, book and pay for a short Test Mode service appointment that finishes before day six. Its completed record supplies the review and earnings screens through the normal workflow.

Write tests with the feature they protect. By day three the booking race must be repeatable in MySQL. If time slips, reduce chart variety, styling, extra filters beyond the required search and optional outbound notifications. Keep role boundaries, real persistence, reservation tests and signed payment handling in the demonstration.

## Risks and responses

| Risk | Action and timing |
| --- | --- |
| JDK and Maven select different runtimes | Before scaffolding, select JDK 21 in the shell, Maven and IDE. Verify the future wrapper reports 21. A compiler release flag alone cannot give JDK 17 a Java 21 compiler. |
| Docker/Compose unavailable | Arrange an approved local engine or a Docker-capable development host. Verify Engine and Compose independently. Run the same MySQL 8.4 Testcontainers cases in CI. An in-memory database cannot validate the chosen lock behaviour. [Testcontainers runtime requirements](https://java.testcontainers.org/supported_docker_environment/) |
| Framework and dependency compatibility | Pin Boot 3.5.16 for this project brief and plan a supported baseline for real deployment. Use Boot-managed Hibernate, Connector/J and Flyway with its MySQL module. Pin a compatible springdoc 2.x version, MapStruct API/processor pair, and Vite/Tailwind/shadcn versions together. Verify a clean migration, generated mapper, OpenAPI document and browser build on day one. [Spring release notes](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/) · [Flyway MySQL dependency](https://documentation.red-gate.com/flyway/reference/database-driver-reference/mysql) |
| Test credentials or provider ingress arrive late | By day one arrange a Test Mode account, key pair, separate webhook secret and an approved publicly reachable HTTPS endpoint for day four. Keep secrets in local configuration. Signed fixtures cover CI. Track a real Test Mode capture as a separate acceptance item. [Razorpay testing guidance](https://razorpay.com/docs/webhooks/validate-test/) |
| Busy inventory, retries and abandoned holds | Keep transactions short and acquire locks in a fixed order. Exercise contention, scheduler downtime, exact expiry and retries. Measure before adding Redis locks. |
| Money captured during local failure | Persist the checkout intent before the remote call. Reconcile ambiguous orders by receipt. Retain verified deferred events. Surface unapplied captures and refunds to admins. |
| Too much UI for one week | Build the payment-status screen and inventory paths first. Reuse forms/tables across roles. Use test fixtures only in test scopes and populate review/demo accounts through actual workflows. |

The review should show the competing requests side by side, the winning inventory rows, then a repeated and a late webhook with their database outcomes. This explains the integrity guarantees more directly than a dashboard screenshot.

## Delivery record

This plan records initial estimates. Use [progress](PROGRESS.md) and the [final report](FINAL_TEST_REPORT.md) for the actual delivery sequence and remaining external approvals.
