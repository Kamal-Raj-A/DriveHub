# Software requirements

DriveHub serves customers, independent car-rental and vehicle-service vendors, and platform administrators. The core acceptance criterion is that a reviewer can follow one rental and one service appointment from approved inventory to a verified test payment, and can inspect what happens when two customers want the same inventory.

## Actors and functional acceptance

| ID | Capability | Acceptance criterion |
| --- | --- | --- |
| F01 | Identity and onboarding | Registration grants CUSTOMER. An active customer can submit one vendor application. Admin approval grants VENDOR and preserves customer access. Only an operator can bootstrap the initial ADMIN. Disabling an account takes effect on its next protected request. |
| F02 | Catalog and availability | Guests and customers can filter published cars by city, make, seats, transmission, daily price and a date range. Results exclude withdrawn cars, unapproved vendors/listings and disabled vendor accounts. Date search excludes occupied or vendor-blocked days. |
| F03 | Vendor inventory | An approved vendor can create and edit its cars, set rates, withdraw a listing and block or reopen date ranges. An inventory change cannot displace an existing booking. Material listing edits require reapproval. Agreed prices survive later rate changes. |
| F04 | Rental reservation | The authenticated customer supplies a car and dates. The server calculates the total and creates a 15-minute PENDING hold atomically. Two different customers racing for an overlapping day can obtain at most one hold for that day. Adjacent ranges may both succeed. |
| F05 | Service appointment | Approved vendors publish priced, non-overlapping appointments for one service bay per vendor. A customer selects a published future slot. Two attempts at the same slot produce at most one active booking. Cancellation or expiry allows a new claim while the slot is still eligible. |
| F06 | Payment | Only the owner can request checkout for an eligible hold. The server creates one test order per booking. A verified capture with the expected order, amount and currency confirms a still-valid hold. A browser callback, an authorization alone or a failed attempt cannot confirm it. |
| F07 | Booking lifecycle | Customers can list and inspect their own bookings, see payment progress and cancel eligible bookings. Expiry or cancellation releases inventory in the same commit. Confirmed bookings complete after their scheduled end. |
| F08 | Vendor operations | A vendor sees only its own bookings and applied Test Mode captures. Group by booking creation date in IST. Show confirmed cancellation refunds, net revenue and pending refund reviews separately. Exclude unapplied attempts. |
| F09 | Administration | Admins decide vendor and listing applications, monitor platform bookings and payments, inspect reconciliation cases and moderate reviews. Account status management remains an operator task. Dashboard totals agree with filtered underlying records. |
| F10 | Reviews | The owner of a COMPLETED booking can submit one review with a 1–5 rating and text. Moderation determines public visibility. The reviewed vendor and car, if any, are derived from the booking. |
| F11 | Notifications and abuse controls | Customers can read booking-state notifications in the app. A retried event produces one notification per transition. Limit login, registration and hold attempts. Return a retry delay when throttled. |

## MVP business decisions

The 30-day cap limits the rows locked by a single rental, and one bay gives a service appointment an unambiguous capacity.

- Use INR, integer paise and one business timezone, `Asia/Kolkata`. Rental dates are local calendar dates. Service times, deadlines and audit timestamps are instants stored in UTC.
- A rental occupies `[startDate, endDate)` for 1–30 days. Pickup and return boundaries are local midnight for this date-only MVP. A new rental or appointment must start at least 15 minutes from the database decision time so checkout has its full hold window. Rental total is the number of occupied days times the snapshotted daily rate. Service total is the snapshotted slot price.
- At `now >= expiresAt` a pending hold has expired, including at exact equality. The worker cleans up in batches. Availability and the next booking attempt honour the deadline even between worker runs.
- Pending holds can be cancelled. A confirmed booking can be cancelled before its scheduled start. Confirmed cancellations receive full test-payment refund review. Completion is time-based after the rental return boundary or service end. A completed, expired or cancelled booking is terminal.
- A payment processed after the deadline or after cancellation goes to an administrator for reconciliation, even if the provider recorded capture earlier. The refund workflow uses the provider's Test Mode dashboard and records a reference. Automated refunds, payouts, tax accounting and live payments are outside the MVP scope.
- Service appointments are for a customer's vehicle and independent of rental inventory. MVP scope uses one service bay, in-app notifications and a single web application.

## Quality requirements and evidence

| ID | Requirement | How to demonstrate it |
| --- | --- | --- |
| N01 | Consistency and recovery | Race two independent MySQL transactions for a middle day and for one slot. Inspect the winner, loser and claim counts. Force rollback after a partial day insert. Restart the app with overdue holds and deferred webhook events. |
| N02 | Payment integrity | Exercise an invalid signature, altered bytes, wrong amount/currency/order, authorization after capture, duplicate event IDs, distinct event IDs for one payment and a late capture. Show booking, payment, inbox, case and notification counts. |
| N03 | Access and privacy | Exercise anonymous, disabled, wrong-role and cross-owner requests. Verify password hashing. Only login returns an access token. Inspect logs and other responses for token leaks. Check all responses and logs for password hashes, provider secrets and raw webhook bodies. |
| N04 | Bounded reads | Paginate lists, cap page size at 100 and bound rental length. A catalog page of 20 results uses a constant number of SQL queries as the page fills. Aim for a warm catalog p95 under 500 ms with 1,000 disposable cars and 10 concurrent readers locally. Record hardware and measurements. |
| N05 | Usability | At 360 px and desktop widths, use the keyboard to search, book, recover from a conflict and read payment status. Provide labelled controls, visible focus, inline validation and accessible status text. |
| N06 | Reproducible operation | Start a clean Compose stack, migrate an empty MySQL 8.4 database and run wrapper verification and frontend checks in CI. Application startup validates required configuration. Redis loss preserves inventory correctness. |
| N07 | Traceability | Follow one request through its booking ID, event disposition and any reconciliation case using redacted logs. Persist actor and time for admin decisions. Show that normal demo data created through the application survives a restart. |

Use the [database design](DATABASE_DESIGN.md) for the enforcing constraints and the [progress checklist](PROGRESS.md) for evidence against these requirements.

## Acceptance status

The [release evidence](FINAL_TEST_REPORT.md) distinguishes verified workflows from pending items. Dedicated administrator user management and completed-booking earnings exports remain future work. Dashboard totals use the documented creation-date cohort and applied payments.

## Phase 10A.2 acceptance criteria

- New customers, vendor applicants and authorized new administrators must verify email before login. Password recovery and changes must revoke previous sessions while preserving approval and role restrictions.
- All roles can reach support and account security. The customer sees the Test Mode restriction and checkout availability before creating a hold.
- Workshop requests remain free of inventory claims until acceptance. Only the workshop can price its offer. Acceptance must withstand revisions, expiry and contention with standard appointments.
- The paying customer can download a clearly marked test receipt. Eligible paid cancellations release inventory and enter audited, simulated full-refund review. Approval and completion are separate. Only completion changes net revenue.

See [verification evidence](PHASE10A2_TEST_REPORT.md).
