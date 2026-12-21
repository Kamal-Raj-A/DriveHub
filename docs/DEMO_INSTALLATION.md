# Downloadable demo verification

[Quick Start](../README.md#docker-quick-start) · [Manual setup](LOCAL_DEVELOPMENT.md) · [Automated acceptance test](../infra/demo/smoke.mjs)

## Isolation model

The dedicated Compose file uses its own project name, networks and volumes. The two published ports bind to 127.0.0.1. Run it by itself. Never combine it with the deployment file. Do not set a project name already used by another stack.

1. A network-disabled helper uses Java SecureRandom to create independent root, database, cache, JWT and shared example-login values. Nothing is written to a source file. Only someone with local Docker access should retrieve the login. Treat all demo containers and the Docker daemon as one trust boundary.
2. MySQL initializes the separate drivehub_demo schema. Redis uses persistence. The ordinary application starts with Mailpit, disabled checkout and the demo profile. Flyway applies V1–V9. No demo classes or SQL are added to the application JAR or deployment Compose file.
3. A separate helper uses the existing JDBC and BCrypt libraries. It connects only to the fixed demo database using the generated password. In a single transaction on an empty user table it creates synthetic, preverified accounts and historical examples. Existing users cause the helper to skip initialization. Nginx waits for the helper to complete. Normal user actions use the real application APIs.
4. The initial dataset has five users, one approved and one pending business, five published vehicles and one pending listing, three maintenance services, 90 appointments over 30 days, three historical rentals, a published review and status notifications. Dates are relative to initialization in India. Native placeholders avoid third-party vehicle image dependencies. Booking counts populate analytics. No capture or revenue data is invented.

The password command displays the original shared password. If someone changes a demo password, use account recovery through Mailpit. To start an independent class exercise, stop the existing demo and use a new Compose project name with `-p` on every command. For the automated test, export the same COMPOSE_PROJECT_NAME for the entire shell instead. Do not remove existing volumes.

## Installation evidence

Tested on Windows with PowerShell, Docker Desktop Linux containers and AMD64. Linux and macOS commands are provided for portability. Those hosts and native ARM64 were not tested in this run.

- Exported staged files into an empty directory with Git. No private environment files, local dependency folders, external mail credentials or previous database volumes were supplied. Docker build and registry caches were available.
- Ran the README Compose startup. MySQL, Redis, Mailpit, Spring Boot and Nginx reported healthy. Both initialization jobs exited successfully. The initial stop and startup retained six users, five bookings, two reviews, 90 slots, nine migrations and one custom service request after exercising the demo.
- After updating the inbox image, repeated startup from a second Git export with a distinct project name and fresh volumes. The same smoke test passed with the revised inbox. The other six images had identical filesystem layers to their scanned builds. After a stop and restart all five services were healthy. The second project retained six users, five bookings, two reviews, 90 slots and nine successful migrations. Both demo projects were stopped without removing volumes.
- The smoke test checks health, frontend connectivity, checkout unavailable, customer, vendor and administrator sign-in, vendor and platform analytics, catalog counts, available slots, rental and service holds, cancellation, notifications, new registration, Mailpit verification, password reset, new-password login and review submission. Run it once before interacting with a new demo. It submits a review for the first completed booking.
- Chrome rendered the verification form and a real synthetic quotation after an API request and vendor response. The [screenshots](screenshots/) contain no OTP or password. Older Test Mode screenshots document separate sessions. No provider checkout was initiated for this release.

## Regression and security evidence

The initial Maven run recorded one failure in an overlapping service-slot test. A roughly 20-minute host time discontinuity coincided with expired authentication and two 401 responses. A full unmodified rerun passed all 73 tests with zero failures, errors or skips. Rental, appointment and signed webhook contention results matched the [previous report](PHASE10A3_TEST_REPORT.md).

Clean npm installation, ESLint, TypeScript, production build and npm audit passed. npm reported zero known vulnerabilities. A repeat OSV batch query for the unchanged 141 Maven runtime coordinates returned no matches. The CI workflow remains separate and requires a push.

Trivy OS package scans of the AMD64 demo reported zero findings across all severities for the web, backend, MySQL, Redis and both helper images. Mailpit 1.27.8 initially returned 152 package matches. The upstream 1.35.1 image returned 12. The digest-pinned [demo inbox build](../infra/Mailpit.Dockerfile) applied Alpine updates including BusyBox 1.38.0-r13 and ran as UID 10001. Its OS rescan returned zero matches. The scanner warned that Alpine 3.25 was absent from its lifecycle list. These counts exclude Go binary analysis, JVM internals, the host and Testcontainers-only images. Rebuild and rescan before any deployment.

The [progress record](PROGRESS.md) covers the subsequent public clone and remote CI. See the [Azure report](PHASE10B_DEPLOYMENT_REPORT.md) for hosted checks. See the [security notes](SECURITY.md) and [deployment gates](CLOUD_DEPLOYMENT.md).
