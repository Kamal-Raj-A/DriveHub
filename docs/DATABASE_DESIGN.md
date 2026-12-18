# Database design

MySQL 8.4 with InnoDB is the system of record. The booking table preserves the commercial agreement. A claim row identifies who occupies a specific car-day or service slot now. Releasing a claim keeps the booking, payment and review history available for audit.

## Relationships

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : holds
    USERS ||--o| VENDORS : owns
    VENDORS ||--o{ CARS : lists
    VENDORS ||--o{ SERVICE_SLOTS : offers
    USERS ||--o{ BOOKINGS : places
    CARS o|--o{ BOOKINGS : rented_in
    SERVICE_SLOTS o|--o{ BOOKINGS : booked_in
    CARS ||--o{ CAR_DAYS : calendar
    BOOKINGS o|--o{ CAR_DAYS : occupies
    SERVICE_SLOTS ||--o| SLOT_CLAIMS : capacity
    BOOKINGS ||--o| SLOT_CLAIMS : holds
    BOOKINGS ||--o| PAYMENT_ORDERS : checkout
    PAYMENT_ORDERS ||--o{ PAYMENTS : attempts
    BOOKINGS ||--o| REVIEWS : earns
    BOOKINGS ||--o{ NOTIFICATIONS : triggers
```

Use `BIGINT` surrogate IDs unless a natural or composite primary key is specified below. Required identity, status, amount and currency fields are NOT NULL. Optional associations and unobserved inbox fields are nullable. Use `utf8mb4` for text and case-sensitive ASCII/binary comparisons for opaque provider IDs and request keys. Money uses integer minor units in `BIGINT`. Quotes use `INR` and billable rates are at least 100 paise. Observed provider currency and amounts are recorded independently so mismatches can be investigated. Store UTC instants as `DATETIME(6)` with UTC database/JDBC sessions. Rental boundaries also keep their local `DATE` values.

## Accounts and inventory definitions

| Table | Principal fields and constraints |
| --- | --- |
| `users` | `id` PK, `email_normalized` UNIQUE, `display_name`, `password_hash`, `status` (ACTIVE/DISABLED), creation and update times. Normalize email consistently before lookup and insert. |
| `user_roles` | PK `(user_id, role)`, FK to users. Allowed roles are CUSTOMER, VENDOR and ADMIN. A vendor can retain the customer role. |
| `vendors` | `id` PK, `owner_user_id` UNIQUE FK to users, `business_name`, `city`, `approval_status` (PENDING/APPROVED/REJECTED), decision time/actor/reason. One account owns one vendor in the MVP. |
| `cars` | `id` PK, `vendor_id` FK, private `registration_normalized` UNIQUE, make, model, city, seats, transmission, `daily_rate_minor`, approval state and `active`. Check seats and price. UNIQUE `(id, vendor_id)` supports the composite booking FK. |
| `maintenance_services` | V5 catalog with vendor FK, name, category, description, location, bounded duration and paise, active flag, owner and public category indexes. Unique (id,vendor_id). |
| `service_slots` | V5 adds a nullable composite service/vendor FK for legacy compatibility, location snapshot and (service_id,offered,starts_at) index. `id` PK, `vendor_id` FK, label, `starts_at`, `ends_at`, `price_minor` and `offered`. Check `ends_at > starts_at` and price. UNIQUE `(id, vendor_id)`. Vendor assignment and times are immutable once referenced by a booking. |

For the single-bay calendar, lock the vendor row when publishing or editing an offered interval. Reject any other offered slot where `existing.starts_at < new.ends_at` and `existing.ends_at > new.starts_at`. This check covers unequal start times as well as exact duplicates. Lock the slot before editing it or withdrawing it. A live claim prevents withdrawal. Adjacent appointments share a boundary safely.

## Bookings and active claims

| Table | Principal fields and constraints |
| --- | --- |
| `bookings` | `id` PK, `customer_id` FK to users, `vendor_id` FK, `kind`, nullable `car_id` and `slot_id`, `start_date` and `end_date`, `starts_at` and `ends_at` UTC, `status`, `created_at`, `expires_at`, `updated_at`. Store `unit_price_minor`, `quantity`, `total_minor` and `currency` as immutable snapshots. Store `request_key` and normalized `request_hash`. UNIQUE `(customer_id, request_key)`, `(id, car_id)` and `(id, slot_id)`. |
| `car_days` | PK `(car_id, rental_date)`, FK `car_id` to cars. A booking claim has `booking_id` and a null `block_reason`. A vendor block has a null `booking_id` and a non-empty `block_reason`. Enforce the two alternatives with a CHECK. Composite FK `(booking_id, car_id)` references `bookings(id, car_id)`. |
| `slot_claims` | `slot_id` is both PK and FK to service_slots. `booking_id` is NOT NULL and UNIQUE. Composite FK `(booking_id, slot_id)` references `bookings(id, slot_id)`. Rebooking a released slot creates a new booking history row. |

Phase 5 migration `V3__rental_snapshots.sql` adds `vehicle_label` (make and model) and `pickup_label` (pickup location and city) to bookings. Rental creation always copies these alongside the V1 price, owner, dates and duration. The migration backfills existing rental rows from their current listing. V5 adds service_label. New appointments snapshot the slot label and location, leaving vehicle_label null. V1 already supplies the unique customer/request key, binary SHA-256 digest, car-day primary key, lifecycle indexes and 15-minute check.

V4 adds next_check_at, check_count and a due-time/indexed ID scan to payment_orders. A conditional update claims the next polling window before the worker contacts Razorpay. V1 supplies the unique booking/order, event ID, provider payment ID, applied order, case key and booking/status notification constraints.

### Booking consistency rules

- `kind=RENTAL` requires a car, null slot, both dates present and `1 <= DATEDIFF(end_date, start_date) <= 30` as two SQL comparisons. Quantity equals that difference. `kind=SERVICE` requires a slot, null car, null rental dates and quantity 1. Encode explicit null checks in both branches. Require `ends_at > starts_at`, a positive unit price and `total_minor = quantity * unit_price_minor`.
- Use FKs `(car_id, vendor_id) -> cars(id, vendor_id)` and `(slot_id, vendor_id) -> service_slots(id, vendor_id)`. This makes the stored vendor agree with the selected resource. The composite unique keys on bookings also give each claim an exact FK target for its own car or slot. Enforce the five booking states with a CHECK and legal transitions with guarded writes under the resource/booking locks.
- V5 adds nullable `bookings.service_label`. New appointments copy the slot name, location (pickup_label), UTC boundaries and price into the booking. No historical booking or payment is rewritten. The application derives UTC rental boundaries in `Asia/Kolkata` and copies service times from the locked slot. Create the booking and all claims with a deadline exactly 15 minutes from the database creation instant. A service verifies claim ownership and rental day count/range before applying a capture.
- Delete claims by booking ID on cancellation, expiry or completion. An unblock operation deletes only the selected car's vendor-block rows. For example, deleting a cancelled booking's claims cannot remove a new customer's later claim for the same date.

## Money, events and audit

| Table | Principal fields and constraints |
| --- | --- |
| `payment_orders` | `id` PK, `booking_id` UNIQUE FK, `receipt` UNIQUE (max 40 chars), `provider_order_id` nullable UNIQUE, expected amount/currency, state (CREATING/READY/RECONCILE) and timestamps. Only READY exposes checkout fields. The receipt exists before the gateway call. |
| `payments` | `id` PK, `order_id` NOT NULL FK to payment_orders, `provider_payment_id` UNIQUE, observed amount/currency, provider status, captured flag, observed time, nullable `applied_order_id` UNIQUE. CHECK that any applied value equals `order_id` and requires captured status and flag. A nullable unique key permits many unapplied attempts and at most one applied capture per order. |
| `webhook_inbox` | `event_id` PK for the configured Razorpay test account, body SHA-256 digest, event type, received time, provider order/payment IDs, observed amount/currency/status/captured flag, processing state (NEW/DEFERRED/PROCESSED/IGNORED/REVIEW), retry count and next attempt. Provider IDs here are observations and may precede a local order mapping. |
| `payment_cases` | `id` PK, `case_key` UNIQUE, reason, optional FKs to event, local order and payment, OPEN/RESOLVED state, created/resolved times, resolving admin FK and resolution/reference. Use one refund case key per provider payment ID for late captures and paid cancellations. Record unresolved order-creation cases by local order ID. |
| `reviews` | `id` PK, `booking_id` UNIQUE NOT NULL FK, rating with CHECK 1–5, text, moderation state (PENDING/PUBLISHED/HIDDEN), timestamps and deciding admin FK. Author and review subject come from the completed booking. |
| `notifications` | `id` PK, `recipient_user_id` FK, `booking_id` FK, `booking_status`, `created_at`, nullable `read_at`. UNIQUE `(booking_id, booking_status)` for customer lifecycle notices. |
| `audit_log` | `id` PK, `actor_user_id` FK for review moderation, action, target type/ID, timestamp, reason and correlation ID. Append only through privileged application services. Store status and references without raw credentials or webhook payloads. |

The order's booking FK and the unique applied order on payments give each booking one applied payment. The event primary key handles transport retries. The payment ID and applied-order keys handle two different events about the same money. These checks address distinct failure cases. Match order/booking snapshots and verify the hold in the same transaction that applies a capture. An unknown order remains replayable in the inbox. [Webhook processing sequence](ARCHITECTURE.md)

## Indexes and operational queries

| Query | Available index or access path |
| --- | --- |
| Public car search and approval queues | `cars(approval_status, active, city, daily_rate_minor, id)`, `cars(vendor_id, id)` and `vendors(approval_status, id)`. Verify with EXPLAIN before adding indexes for combinations of optional filters. |
| Rental availability and release | Check for an occupied day using the `car_days(car_id, rental_date)` PK range with `date >= start AND date < end`. Join its booking to exclude expired PENDING holds. A block or an active booking excludes the car. Index `car_days(booking_id, car_id)` supports release and its FK. |
| Offered service times | `service_slots(vendor_id, offered, starts_at, id)` for the calendar. Probe slot_claims by PK and its booking for availability. |
| Customer/vendor history and earnings | `bookings(customer_id, created_at, id)` and `bookings(vendor_id, status, ends_at, id)`. V6 adds (created_at, id) and (vendor_id, created_at, id) for dashboard activity. Group applied captures by booking creation date. Subtract only confirmed cancellation refunds for net revenue. |
| Lifecycle jobs | `bookings(status, expires_at, id)` for expiry and `bookings(status, ends_at, id)` for completion. Process bounded batches. |
| Recovery and moderation | `webhook_inbox(state, next_attempt_at, event_id)`, `payment_orders(next_check_at, id)`, `payment_cases(state, created_at, id)`, `reviews(moderation_state, id)` and `notifications(recipient_user_id, created_at, id)`. |

V6 allows nullable notification booking references and statuses for non-lifecycle updates. Unique event_key supports business and case events, with message and destination fields. The existing booking/status uniqueness still protects confirmations. Unread, published review and booking activity indexes support inbox, moderation and reporting reads. Payment cases add refund_confirmed, default false. Earlier free-text resolutions do not imply refunds. Audit entries record review decisions, moderator, reason and time.

The V1 baseline creates the agreed tables and dependencies. V2 extends cars with the model year, vehicle type, fuel, pickup location, description, JSON image URLs, creation time and admin decision fields. Legacy listings retain their original fields and can have null values for the new specifications until edited. Subsequent phases add behaviour through feature services and use new versioned migrations for schema changes. Use restrictive FKs for history, logical withdrawal for listings and disablement for users. Apply migrations to empty and previously migrated schemas and run Hibernate with `ddl-auto=validate`.

## Release verification

V1–V6 are the release baseline. The regular V5 database upgraded via Spring Boot Flyway and retained the account, vehicle, booking and applied capture counts. An isolated V5 upgrade test preserved its fixture user. See [verification details](FINAL_TEST_REPORT.md).

## Forward migrations after the V6 release

| Migration | Invariants and relationships |
|---|---|
| V7 account security | users gains security_version, verification and verified_at. Existing users retain LEGACY status, new users default to PENDING. account_challenges has a composite user/purpose key, unique 32-byte digest, email binding, issue/expiry instants and attempt count. |
| V8 service requests | service_requests links one customer and workshop to a UUID and at most one unique booking. Customer/date, vendor/date, state/expiry and recent indexes support lists. quote_options keys each reference, revision and slot. request_events indexes reference and event ID and retains the actor and decision. Claims remain in the original booking tables. |
| V9 refund audit | payment_cases gains customer_reason and refund_step plus a queue index. refund_events references the case and actor, with one event per case and stage. The existing confirmed flag drives net revenue. |

Keep V1–V6 unchanged. Take a backup before upgrading. Verify the migration history, legacy access, existing reservations and payment counts before accepting writes.
