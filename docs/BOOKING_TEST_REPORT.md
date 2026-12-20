# Rental booking verification

## Reservation transaction

MySQL owns the booking and its calendar claims. Each create attempt opens a fresh READ COMMITTED transaction. The request carries a car ID, pickup date, exclusive return date and idempotency key. Authentication supplies the customer. The locked listing supplies the vendor, labels and rate. The backend calculates the total in integer paise and stores a snapshot. Changing the car later leaves the agreement intact.

1. Look up the customer/key pair, lock the car by primary key and repeat the key check. Matching input replays the existing booking with its current state. The normalized SHA-256 digest includes the operation, car and both dates.
2. Recheck publication and vendor eligibility. Lock due bookings on that car by ascending ID, read the database clock and settle them. Validate the pickup lead time and check the entire requested range.
3. Insert a PENDING booking with a deadline exactly 15 minutes after the database decision time. Insert one claim per day in ascending order and write the transition notice. Commit all three together.
4. A duplicate car/day rolls back the entire attempt. A racing customer/key insert resolves the winner after rollback in a fresh transaction. Persistent lock contention returns a retryable 503 after up to three create attempts with jitter. Each connection uses a configurable three-second InnoDB lock wait by default.

Cancellation, the worker, vendor blocking and the future capture transaction all take the car lock first. The worker discovers up to 100 due rentals per state per scan, then processes each in its own transaction. Only claims matching the transitioning booking ID are deleted. Expiry also runs lazily during reservation and vendor blocking. Public availability ignores overdue unpaid holds.

## Measured contention

`RentalBookingTest.hundredCustomersWithRedisOffline` created 100 distinct active CUSTOMER accounts in disposable MySQL 8.4.13. Each request passed a signed JWT through Spring Security and supplied a distinct request key for the same car and three rental days. A ready/start barrier released all 100 virtual threads together. MockMvc dispatched the requests through the application, and the connection pool admitted transactions as connections became available.

| Observation | Actual |
| --- | ---: |
| Concurrent requests released | 100 |
| HTTP 201 | 1 |
| HTTP 409 with RESOURCE_UNAVAILABLE | 99 |
| Other responses or unexpected errors | 0 |
| Booking history rows / active PENDING rows | 1 / 1 |
| Persisted car-day claims | 3 |
| Duplicate dates / partial bookings / orphaned claims | 0 / 0 / 0 |

The test queries the committed tables after all requests finish. It counts unique rental dates, compares each booking's quantity with its owned rows and checks for claims without a matching booking. A separate rollback test installs a disposable MySQL trigger that introduces a second-day collision after the availability check. The booking insert, first-day claim and injected row all roll back. A fresh attempt then claims all three days.

## Retry, lifecycle and infrastructure evidence

- Eight concurrent same-customer, same-key requests yielded one 201 and seven 200 responses with the same booking ID. A changed payload returned 409 IDEMPOTENCY_KEY_REUSED. The same key on two different cars also produced one winner and one key-reuse error. Another customer could use that key independently.
- Adjacent rentals succeeded. Full and partial overlaps failed. A vendor block raced a customer hold and exactly one operation acquired the range. Holding one car lock on a separate connection allowed the other car to book and caused the busy car to return 503. Retrying after releasing the lock succeeded.
- Repeat cancellation returned the original cancelled booking and preserved the replacement booking's two claims. Two competing worker scans, a cancellation and a fresh reservation produced one expired booking, a complete replacement hold and an intact vendor block. A subsequent reservation also reclaimed an overdue hold between scans.
- A test froze only its MySQL session clock at the exact expiration timestamp. The locked capture interface returned EXPIRED and the transaction released the claim. A later cancellation returned HOLD_EXPIRED.
- Customer and vendor reads were owner scoped. The tests checked administrator monitoring, status/date filters, input validation, inactive listings, disabled vendor accounts, price and pickup snapshots, and confirmed-rental completion using a database-only fixture.
- The booking test class ran in a separate application context with MySQL and an unreachable Redis endpoint, and the stress test explicitly observed a Redis connection failure. The existing catalog suite separately exercised its Redis cache. Redis distributed locking is deferred. A lease would add a second coordinator for every reservation while MySQL still requires the same row lock and unique constraint.

## Build verification

The clean Java 21 Maven Wrapper build passed 19 tests with zero failures, errors or skips. Ten tests exercised rental booking with Redis offline. Nine existing infrastructure, authentication and catalog tests passed. A clean npm installation, ESLint, TypeScript checking and the production Vite build succeeded.

Headless Chrome exercised the real API on a fresh Compose stack. The browser run covered vendor onboarding, admin approval, listing publication, mobile car details, calendar block/unblock, two customer sessions with competing quotes, the pending countdown, history, unpaid cancellation and successful rebooking. Both vendor and admin status filters opened the cancelled booking. The disposable stack and volumes were removed after the run.

## Reproduce

Use JDK 21 and a running Docker engine. From `backend/` in PowerShell:

```powershell
.\mvnw.cmd -B -ntp verify
.\mvnw.cmd -B -ntp '-Dtest=RentalBookingTest#hundredCustomersWithRedisOffline' test
.\mvnw.cmd -B -ntp '-Dtest=RentalBookingTest' test
```

On Linux or macOS use `./mvnw`. The focused stress command prints the `RENTAL_STRESS` counters and fails on any mismatch. The tests create isolated containers and generate disposable credentials. The trigger privilege setting applies only to the booking test container.

From `frontend/`, run `npm ci`, `npm run lint`, `npm run typecheck` and `npm run build`. The [local development guide](LOCAL_DEVELOPMENT.md#try-a-rental-reservation) gives a two-customer demonstration using the normal application routes.

## Limits

This is a contention and database-integrity test using a single application process. It does not measure network throughput, production latency percentiles or multi-host failover. Local Flyway reports a MySQL version-support warning while successfully applying all three migrations. Phase 6 must verify real captured payments and atomically apply the financial effect before allowing a reservation to become CONFIRMED.

## Release follow-up

This report preserves the original milestone evidence. See [final verification](FINAL_TEST_REPORT.md) for the Phase 9 regression, V6 migration and hosted Test Mode service payment. The [Phase 10A report](PHASE10A_REPORT.md) covers the current framework and CI results.

## Subsequent verification

The [Phase 10A.2 local report](PHASE10A2_TEST_REPORT.md) covers the 61-test suite, inventory contention, signed event replay and browser review. This report retains the evidence from its original milestone.
