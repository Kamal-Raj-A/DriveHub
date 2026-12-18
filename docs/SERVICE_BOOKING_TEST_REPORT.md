# Service booking verification · 13 December 2026

## What protects the appointment

Flyway V5 links a vendor’s catalog to the V1 calendar. The API accepts one UTC instant for publication. The UI interprets local inputs in Asia/Kolkata. MySQL supplies decision time. Publication and reservation require at least 15 minutes of lead time. Publication fixes the label, location, duration and paise. The server derives the end time. Blocking and republishing replaces an unreserved time without rewriting history.

The vendor row represents one bay. Under READ COMMITTED, each writer locks it before touching the schedule. Publication rejects any offered interval where the existing start is before the proposed end and the existing end is after the proposed start. Adjacent intervals are valid. Even inactive services keep their offered intervals until blocked.

Reservation locks the vendor then slot, checks the customer request key again, settles an overdue owner, checks eligibility and tests overlapping claims across service IDs. MySQL commits the booking, one slot claim and transition notice together. The claim primary key prevents duplicate ownership of the slot. Its composite foreign key guarantees the booking references that slot. The vendor lock and overlap query protect different slot IDs. Direct database writers must follow the same protocol.

Cancellation, expiry, completion and payment take the same inventory locks before booking and financial rows. Deletion by booking ID protects replacements. Capture requires a matching active claim and an unexpired hold. Order creation, verified webhook processing, reconciliation and refund review share the rental payment engine. External requests run outside inventory transactions.

## Reproduction

Run with Java 21 and Docker from the repository root in PowerShell.

```powershell
Set-Location backend
.\mvnw.cmd -B -ntp verify
.\mvnw.cmd -B -ntp '-Dtest=PaymentIntegrationTest$Appointments' test
Set-Location ../frontend
npm.cmd ci
npm.cmd run lint
npm.cmd run typecheck
npm.cmd run build
```

The nested appointment suite reuses the existing MySQL 8.4 Testcontainers payment fixture. Redis points at an unavailable port. Payment responses come from a deterministic gateway double. MockMvc uses authenticated requests, Spring transactions and real MySQL connections. The race releases 50 virtual threads together through a barrier. Pool capacity limits how many transactions reach MySQL at one time. This measures correctness under contention, not production throughput.

## Measured results

Maven Wrapper verification passed 39 tests, including the previous 32, with zero failures, errors or skips. A first run exposed a proxied dependency access error on the booking path. Constructor injection corrected it before the full rerun. Clean npm installation, ESLint, TypeScript and Vite production build passed after correcting the selected button variant.

| Final run | Measured outcome |
| --- | --- |
| 50 customers, one slot, distinct accounts | 1 HTTP 201, 49 HTTP 409, 0 unexpected responses |
| Post-race MySQL inspection | 1 active booking, 1 matching claim, 0 double-bookings, 0 orphaned claims |
| Overlapping publications across services | 1 created, 1 conflict |
| Concurrent reservations for overlapping imported slot IDs | 1 created, 1 conflict |
| Vendor block versus hold | Exactly one operation succeeded, the other returned 409 |
| Rental regression, 100 customers | 1 created, 99 conflicts, 3 claimed days |
| Existing 50-delivery webhook race | 50 acknowledgements, 1 financial effect |

The tests also checked pending-vendor denial, cross-vendor restrictions, catalog filtering and deactivation, past and fractional-minute rejection, adjacent appointments, independent vendor capacity, replay and key mismatch, immutable booking terms, claimed-slot withdrawal denial and vendor completion eligibility. Duplicate signed service webhooks confirmed one booking with one applied payment. Both cancelled and expired appointments accepted a replacement. Late captures opened review cases without affecting the new owner.

## Browser verification and limitations

A disposable localhost Compose stack applied V1–V5 to fresh MySQL. Playwright drove headless Chrome against the packaged API and production preview. Fixture registration, vendor approval and the comparison rental used real local APIs. The first browser selector also matched page metadata. Scoping it to the form resolved that harness error.

The final run passed vendor publication, mobile customer date selection and reservation, access to Pay Now, vendor booking details, admin catalog and service booking visibility, customer cancellation and opening the existing pending rental. The booking screen fit a 390-pixel viewport. The temporary stack and volumes were removed.

Phase 7 did not include a hosted service checkout. The real ₹10 Test Mode result in the payment report was a Phase 6 rental. Public webhook delivery remains pending. V5 was verified on disposable databases. The development database subsequently migrated through V6. The MVP supports one bay, whole-minute starts and fixed published terms. Completion is time-based. Vendor blocking may need to wait for the expiry worker to clear a stale claim.

## Release follow-up

This report preserves the original milestone evidence. See [final verification](FINAL_TEST_REPORT.md) for the Phase 9 regression, V6 migration and hosted Test Mode service payment. The [Phase 10A report](PHASE10A_REPORT.md) covers the current framework and CI results.

## Subsequent verification

The [Phase 10A.2 local report](PHASE10A2_TEST_REPORT.md) covers the 61-test suite, inventory contention, signed event replay and browser review. This report retains the evidence from its original milestone.
