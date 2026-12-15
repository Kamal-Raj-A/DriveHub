# Phase 8 verification · 13 December 2026

Local baseline `1167b0b` records approved Phase 7 following Phase 6 checkpoint `743b9ef`. All new tests used independent data. The owner’s database, environment and original migrations were left untouched.

## Owner-reported acceptance

The owner verified healthy Docker MySQL and Redis, the V4 to V5 development upgrade, the API on port 8080 and connected frontend on 5173. They created and signed in as an administrator, registered and approved a vendor, created and published a vehicle, registered and authenticated a customer and observed the 15-minute checkout window.

The owner reported a successful Razorpay **Test Mode** Netbanking payment on 13 December 2026. The Kia Seltos rental from Koyambedu, Chennai runs from 16 December up to 19 December exclusive. Three days at ₹2,499.88 total ₹7,499.64. The booking showed CONFIRMED, the payment showed CAPTURED and the dashboard record matched. This is separate from automated evidence. Contact details and transaction identifiers are omitted.

## Rules and implementation

- **Reactivation.** Approval previously rejected inactive listings while editing could leave them pending. My Fleet now offers Request reactivation. The owner lock and resource check precede resetting approval and activating the submission. Only a fresh administrator decision can make it public. No automatic state repair, claim release or payment rewrite occurs.
- **Reviews.** Both booking kinds use the same owner and COMPLETED check. One row per booking, rating 1–5 and 1–2000 nonblank characters. Authors may edit at any time. Every edit removes publication until another decision. Moderators must give a reason. Decision and audit record commit together. Public pages aggregate only PUBLISHED rows and return no booking ID. React renders review content as text.
- **Notifications.** Existing lifecycle rows cover reservation, expiration, cancellation and completion. Confirmation combines capture and booking status in one unique notice. Approval decisions execute under their existing locks. Case updates use unique case and state keys. The bell polls every 30 seconds. Read mutations are scoped to the signed-in recipient.
- **Presentation.** Original vector artwork, live featured listings, search, workshop cards, reservation status, responsive role navigation and a lazy-loaded Recharts dashboard. The development health indicator is in the footer. No business fixtures ship in the UI.

## Test Mode analytics

Vendor scope comes from the current account. The admin report includes platform counts. Inventory, upcoming confirmed appointments and open exceptions are current snapshots. Active cars count the active flag independently of approval. The booking and revenue cohort uses creation dates in Asia/Kolkata, inclusive at both ends. Recent bookings show the latest five independently of the cohort filter. The chart shows up to 90 populated cohort days.

Gross is the sum of applied captured payments in paise, including paid bookings later cancelled. Each order has at most one applied payment. Pending refund value covers open paid cancellations. Confirmed refunds count the full applied amount only when an admin explicitly attests to the provider refund and records a reference. Historical free-text decisions default to unconfirmed. Net subtracts confirmed refunds from gross. Partial refunds and automated provider refunds are outside scope. Other open reconciliation cases are counted separately, with unassociated cases visible only platform-wide. These figures describe simulated activity, not vendor payouts.

## Request limits

| Environment setting | Default per 60 seconds |
| --- | ---: |
| DRIVEHUB_LIMITS_LOGIN | 20 |
| DRIVEHUB_LIMITS_REGISTER | 15 across both signup endpoints |
| DRIVEHUB_LIMITS_BOOKING | 30 across both booking types |
| DRIVEHUB_LIMITS_ORDER | 30 |
| DRIVEHUB_LIMITS_CATALOG | 180 |

Use positive integers. Redis runs increment, expiration and retry calculation atomically. Identity is the authenticated account or servlet peer address. The interceptor ignores forwarded headers. Shared proxy addresses may share a quota. Configure trusted proxy boundaries before deployment. An outage opens a five-second local fallback interval with a per-process window, capped at 10,000 keys. Excess new keys receive 429. Redis and local counters can differ across failover or instances. Responses include Retry-After. Webhooks bypass these quotas and retain their signature and payload checks. The existing short Redis filter cache remains non-authoritative. MySQL owns allocations and financial transitions.

## Dependency and database review

| npm audit | Low | Moderate | High | Critical |
| --- | ---: | ---: | ---: | ---: |
| Before, all | 1 | 7 | 2 | 0 |
| Before, production | 0 | 0 | 1 | 0 |
| After clean install, all and production | 0 | 0 | 0 | 0 |

The production high finding was direct React Router 7.13.2. The development high finding was direct Vite 7.3.1. Updated to 7.18.7 and 7.3.8 respectively. Direct typescript-eslint moved from 8.51.0 to 8.75.0 to address the moderate chain involving minimatch, parser, plugin, utilities and typescript-estree. A non-forced lockfile fix addressed the remaining transitive esbuild finding. No major upgrade or forced fix was used. ESLint 9.39.2 is deprecated. Plan a coordinated major upgrade with compatible plugins. A clean npm audit is a point-in-time result for this dependency tree.

Boot-managed Flyway 11.7.2 warns that its tested MySQL ceiling is 8.1. Both fresh V1–V6 installation and a V5 to V6 upgrade with a retained fixture user passed against MySQL 8.4. The [Redgate compatibility matrix](https://documentation.red-gate.com/flyway/getting-started-with-flyway/system-requirements/supported-databases-and-versions) does not verify a specific replacement for this Boot dependency set. No version override was made. The regular database will migrate when the updated backend next starts.

## Measured verification

| Check | Observed |
| --- | --- |
| Java 21 Maven Wrapper verify | 46 tests, 0 failures, 0 errors, 0 skipped |
| Rental race | 100 attempts, 1 creation, 99 conflicts, 3 valid days, 0 orphaned or partial claims |
| Appointment race | 50 attempts, 1 creation, 49 conflicts, 1 active booking, 1 claim, 0 orphans |
| Signed webhook race | 50 acknowledgements, 1 payment effect, 1 confirmation notice |
| Concurrent review creation | 1 HTTP 201 and 1 HTTP 409 |
| Redis | Sixteenth registration from one address returned 429 despite changing forwarded headers. With Redis offline the 31st order request returned 429 and a signed webhook still confirmed the booking. |
| Frontend | Clean npm install, lint, typecheck and production build passed. No separate frontend unit-test script is defined. |

The original 39 backend tests ran alongside seven new tests. New coverage includes owner-only reactivation, moderation, editing and visibility, inbox isolation and replay, dashboard scope, an extra unapplied capture, refund accounting, Redis enforcement and schema upgrade.

The JdbcClient spy measured two SQL calls each for catalog search, public reviews and admin booking history. The admin dashboard used 12 fixed queries. These counts cover the feature SQL calls in the integration fixture, excluding other persistence mechanisms and browser requests. They are not latency measurements.

Headless Chrome exercised the packaged backend and Vite preview on loopback. Desktop and 390-pixel landing layouts, the mobile catalog, vendor metrics, reactivation, workshop publication, mobile customer dashboard, mark-all-read, appointment reservation to Pay Now, admin dashboard, reapproval, empty moderation queue, service monitoring, cancellation and existing rental details passed. The first attempt timed out at sign-in and a retry required an exact reactivation button selector. The final checks passed. Moderation with actual review content and refund accounting were API-tested. The browser stopped short of external checkout. Test Compose containers were stopped and named volumes retained.

## Reproduce

Start Docker and use Java 21 and Node 22 from the repository root.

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
```

For the UI follow the README startup instructions. In separate sessions deactivate and resubmit a vendor vehicle, verify public absence, approve it as admin, then check the vendor inbox. Reserve a future appointment as a customer and verify the unpaid booking and cancellation in each dashboard. For review moderation use a completed Test Mode booking, submit a rating, publish it and then hide it. Verify that the public average updates after refreshing. Phase 9 verified hosted service payment and remote CI. Full accessibility testing, external webhook delivery and public deployment remain open.

## Release follow-up

This report preserves the original milestone evidence. See [final verification](FINAL_TEST_REPORT.md) for the Phase 9 regression, V6 migration and hosted Test Mode service payment. The [Phase 10A report](PHASE10A_REPORT.md) covers the current framework and CI results.
