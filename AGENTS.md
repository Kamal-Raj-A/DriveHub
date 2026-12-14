# Working on DriveHub

These instructions apply throughout the repository. Read the [requirements](docs/SRS.md), [architecture](docs/ARCHITECTURE.md), [schema](docs/DATABASE_DESIGN.md), [API contract](docs/API_CONTRACT.md) and [progress checklist](docs/PROGRESS.md) before changing a feature.

## Scope and workflow

- Phase 1 covers architecture, documentation and `.gitignore`. Begin a later phase when the project owner approves it. Keep system software installation and a GitHub push subject to the owner's explicit approval.
- Deliver one end-to-end use case per change. Record completed evidence and outstanding work in the progress checklist. Update affected contracts and diagrams when behaviour changes.
- Keep the requested stack. Target Java 21, pin a supported Spring Boot 4.2.x patch and commit the Maven Wrapper and npm lockfile with the scaffold. Use deterministic builds in CI. Use disposable test fixtures and create demonstration records through real application flows.

## Backend and persistence

- Build a modular monolith under `backend/`. Group by business feature. Expose a small application interface for each feature and keep its repositories internal. Place transaction boundaries on service use cases. Controllers validate request DTOs and return response DTOs. MapStruct maps explicit fields.
- Enforce Spring Security roles and resource ownership on the server. Resolve the customer or vendor from the authenticated account. Deny access by default. Use Bean Validation and a central exception handler with stable problem codes. Redact credentials, tokens, raw webhook bodies and payment details from logs.
- Use Flyway migrations and Hibernate schema validation. Change an applied migration with a new versioned migration. Use DTO projections, fetch plans and pagination for lists. Disable Open Session in View. Verify query counts on representative pages.
- Store currency in integer minor units. Persist UTC instants and use `Asia/Kolkata` for rental calendar dates. Validate prices on the server and preserve the agreed price on each booking.

## Inventory and payments

- Route every create, block, cancel, expire, complete and capture decision through the documented lock order. Claim rental days in `[startDate, endDate)` using the unique car/date key. A service slot supports one active claim. MySQL enforces both invariants.
- Apply the 15-minute deadline using database time after acquiring locks. Commit the state transition, inventory changes and associated local records together. Keep remote calls outside database transactions.
- Create Razorpay orders on the server using Test Mode credentials supplied at runtime. A verified raw-body webhook or authenticated provider API lookup must supply matching capture evidence. Route both through the same locked confirmation transaction. Deduplicate both the provider event and the financial effect. Route late or ambiguous payments to reconciliation.
- Keep signing material, database credentials and provider secrets outside version control. Only the test key ID and checkout fields may reach the browser. Any variable exposed by Vite is public.

## Frontend and verification

- Group React features under `frontend/`. Use typed API DTOs, React Router for navigation and TanStack Query for server state. Provide keyboard-accessible forms and usable loading, empty, conflict and error states at phone and desktop widths.
- Test policy with Boot-managed JUnit Jupiter and Mockito. Use independent transactions against MySQL 8.4 Testcontainers for uniqueness, rollback and races. Verify webhook replays, timeouts, expiry and cross-vendor access. Use test-only fixtures for gateway calls in CI.
- Once scaffolding exists, verify with the project's `mvnw verify` (Windows `mvnw.cmd verify`), `npm ci`, frontend lint/typecheck/build and a clean Compose startup. Record actual outcomes.
