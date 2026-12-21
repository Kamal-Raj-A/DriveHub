# System architecture

DriveHub uses one Spring Boot process and one InnoDB database. A reservation can therefore acquire inventory, record its price and commit its state in one local transaction. This modular monolith uses the same inventory rules with a local MySQL container or a managed MySQL server. The payment provider remains a separate system, so checkout needs a recovery path across two commits.

```mermaid
flowchart LR
    Web["React SPA"] -->|JSON / JWT| API["Spring Boot API"]
    Web -->|Checkout with test order ID| RP["Razorpay Test Mode"]
    API -->|Create order| RP
    RP -->|Signed webhook| API
    API -->|Transactions and inbox| SQL[("MySQL 8.4")]
    API -->|Filter cache and rate limits| Redis[("Redis")]
    Jobs["Scheduled jobs in the API process"] -->|Expire, complete, process inbox| SQL
```

## Feature boundaries

Backend features live under `backend/src/main/java/com/drivehub/`. Each feature owns its writes and exposes application services. Small web, domain and persistence packages can live inside a feature. A workflow service coordinates cross-feature commands in the same transaction without exposing a repository to another feature.

| Feature | Responsibility |
| --- | --- |
| `identity` | Registration, password hashing, JWT validation, roles, vendor applications and decisions, controlled admin bootstrap |
| `catalog` | Car ownership, approval, pricing and public search |
| `servicing` | Vendor service calendar, offered slots, prices and overlap checks for a single bay |
| `booking` | Hold invariants, car-day inventory including vendor blocks, slot claims, lifecycle and booking history |
| `payment` | Gateway adapter, checkout order intents, signature verification, event inbox, payment facts and reconciliation |
| `review` and `notification` | One review per completed booking, moderation and durable in-app booking updates |
| `reporting` | Vendor and admin dashboards scoped by role and booking creation date |

Vendor and admin commands live in the feature that owns the data. The vendor and admin packages reserve namespaces. Identity uses JPA and MapStruct. Inventory and payment operations use parameterized JDBC for explicit lock order and projections.

The React client uses Router for customer, vendor and admin screens, TanStack Query for server data and Recharts for aggregate DTOs. Feature forms share accessible shadcn/ui components and Tailwind styles. Re-fetch availability on conflict and booking status after checkout. An interrupted checkout can resume from booking history.

## Authentication, configuration and reads

- Registration grants CUSTOMER. Vendor approval adds VENDOR. Use the development bootstrap only in the dev profile. For a fresh private deployment follow the [first administrator procedure](CLOUD_DEPLOYMENT.md#first-administrator). Spring Security checks an allow-listed JWT algorithm, signature, issuer, audience and expiry. Passwords use BCrypt with cost 12.
- For the MVP, issue a 15-minute bearer access token kept in browser memory. A reload or expiry requires login again. Logout discards the token. Protected requests resolve the current account status and roles in MySQL, so a disable or role change takes effect on the next request. Vendor services additionally scope queries to the owner's vendor ID.
- Use HTTPS for shared environments, same-origin API routing and DTO validation at the HTTP boundary. Only the webhook route accepts Razorpay's signature as its credential. Configure database and Redis connections, JWT signing material, Razorpay test key/secret, and a distinct webhook secret through the environment. Validate Test Mode configuration at startup. Inject `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET` and `RAZORPAY_WEBHOOK_SECRET` separately. Keep gateway operations unavailable when credentials are missing, disabled or outside Test Mode. The rest of the application can still start. Checkout receives only the test key ID and order fields.
- Identity uses explicit fetch plans and the catalog uses JDBC projections. Open Session in View is disabled. Cache only public filter options such as cities and makes for a short TTL (initially 60 seconds). Invalidate after catalog changes commit. Visibility, quotes, availability and payments read MySQL.
- Redis rate-limits login, signup and hold attempts by suitable IP/account keys with expirations. If Redis is unavailable, use a bounded in-process limiter for the single-instance demo and read filter options from MySQL. A MySQL outage returns a retryable service error.

## One inventory transaction

Use short Spring service transactions with InnoDB and READ COMMITTED. For an inventory operation, lock the car for rentals or the vendor and then the slot for appointments with `SELECT ... FOR UPDATE`, then any affected bookings in ascending ID order, then the local payment order and payment if required. A slot-definition change takes the vendor row first to serialize overlapping schedule edits, then the slot. A webhook worker may lock its own inbox row before this sequence. Other paths never wait for inbox rows while holding a resource lock. [InnoDB locking reads](https://dev.mysql.com/doc/refman/8.4/en/innodb-locking-reads.html)

1. Resolve the authenticated customer and an existing request key. Under the resource lock, check ownership/eligibility as applicable, approval, active status, dates and current rate. Re-read database UTC time after acquiring contended locks. Expire overdue holds for this resource and delete just their claims.
2. For a fresh request, create the PENDING booking, store the agreed price and set `expiresAt = databaseNow + 15 minutes`. Insert every date in ascending order for a rental, or one slot claim for a service booking. Include the in-app notification in the commit. A vendor maintenance block uses the same car lock and car-day key.
3. A duplicate inventory key or occupied interval rolls back the entire new booking. Return `409 RESOURCE_UNAVAILABLE`. The primary key protects the date even if a code path omits its application check. Requests for different cars can proceed independently.
4. A repeated customer request key with identical normalized input returns the original booking. A different payload under that key conflicts. If two inserts race on that key, roll back the loser and read the winner in a fresh transaction. Retry a deadlock victim a bounded number of times with jitter in a fresh transaction. Return a retryable error if contention persists.

For example, one customer asks for 10–12 March and another for 11–13 March. Both need the row for 11 March. The first commit owns it. The other transaction cannot leave a booking or a stray claim for 12 March. A booking from 12 to 13 March can still succeed if the 12th is free.

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> CONFIRMED : eligible verified capture
    PENDING --> CANCELLED : owner cancels
    PENDING --> EXPIRED : deadline reached
    CONFIRMED --> CANCELLED : owner cancels before start
    CONFIRMED --> COMPLETED : scheduled end reached
    EXPIRED --> [*]
    CANCELLED --> [*]
    COMPLETED --> [*]
```

An expiry/completion job scans indexed candidates about once a minute. Read candidate IDs without holding locks, then process each under the resource-first protocol. Recheck the state and DB clock. Change the state, release exactly that booking's claims and write its notification in one commit. Cancellation uses the same protocol. A paid cancellation also opens a refund case in that commit. At exact expiry, an attempted cancellation or capture materializes EXPIRED. Return the decision after the transaction commits so a mapped HTTP conflict cannot roll back cleanup. Availability reads ignore overdue holds. On restart the worker scans overdue candidates again.

### Phase 5 implementation

`RentalReservations` runs each attempt in a fresh READ COMMITTED transaction. It looks up the request key before and again after locking the car. A lookup after a duplicate booking insert runs outside the rolled-back transaction. JDBC projections return agreed vehicle and pickup labels, price and dates. The worker and vendor block path use the same rental lifecycle service. The injected UTC clock reads MySQL on the transaction connection. A guarded state change writes its customer notification in the same commit.

Redis distributed locking is deferred. All writers already serialize on one indexed car row, and the database constraint protects every day even during a Redis outage. A second lock would add acquisition latency and lease failure modes. The booking test report records the measured behavior with Redis unreachable.

The payment ledger calls `RentalLifecycle.lockForCapture` inside its payment transaction after verifying an event. It locks the car or vendor and slot, then the booking, settles overdue states, then returns the deadline, stored amount, currency, state and claim integrity. The caller must recheck the deadline when applying the capture and commit the payment effect and booking transition together.

### Phase 7 implementation

The servicing feature owns service terms and serializes calendar writes on the vendor primary key. This stable row exists even when the calendar is empty. Half-open overlap checks run under that lock across all services, including offered times hidden by deactivation. The same lock precedes slot, booking, claim and financial locks for reservations, release and capture. A second interval check on claims protects imported overlapping IDs. Independent vendors do not share a bay lock.

The booking feature reuses the transaction retry and idempotency path, database clock, notification write and worker. A service holds one slot instead of a range of days. The shared capture transaction checks claim ownership via the composite foreign key. A late payment goes to review and cannot reclaim a released slot. Razorpay calls run outside these locks.

## Checkout across the provider boundary

1. Lock the resource and booking, authorize the owner and recheck the deadline. Insert one local order intent with a unique booking ID, stable receipt and expected amount/currency. Commit. Only the request that inserted the intent makes the outbound create-order call. Concurrent callers can poll.
2. Send the server snapshot to Razorpay in Test Mode. Validate its response and store the provider order ID in a second short transaction. Return checkout fields only for a still-eligible hold. If a timeout or crash makes the outcome uncertain, keep the intent, reconcile against the provider by receipt and verify the amount/currency. A stale creating intent also enters reconciliation. Reuse the matched order. An unresolved intent has no automatic second create call. [Razorpay Orders API](https://razorpay.com/docs/api/orders/create/)
3. The backend checks Checkout's HMAC against the stored order ID and payment ID, then fetches the provider payment. Verified callbacks, signed webhooks and receipt/order recovery use one capture ledger. The browser polls the booking for its decision. [Checkout integration](https://razorpay.com/docs/payments/payment-gateway/web-integration/standard/integration-steps/)

## Webhook receipt and processing

```mermaid
sequenceDiagram
    participant R as Razorpay
    participant A as API
    participant D as MySQL
    participant W as Inbox worker
    R->>A: Raw bytes, signature, event ID
    A->>A: Verify HMAC before parsing
    A->>D: Lock event and process known order under car and booking locks
    A->>D: Commit inbox, payment decision and notification or deferred event
    A-->>R: 204 after commit
    W->>D: Retry deferred events through the same ledger
```

Verify `X-Razorpay-Signature` as HMAC-SHA256 over the exact request bytes with the webhook secret using constant-time comparison. Require `X-Razorpay-Event-Id`. Reject invalid signatures before parsing or storing payload fields. Keep a digest and the minimal normalized fields needed for replay. A repeated ID with the same digest is an acknowledged duplicate. Flag a different digest under the same ID as an integrity incident and preserve the original. Acknowledge only a durable receipt. If inbox storage fails, return a retryable failure. [Razorpay webhook validation and event ordering](https://razorpay.com/docs/webhooks/validate-test/)

| Verified input or condition | Worker decision under lock |
| --- | --- |
| `payment.captured` for a known order | Match the provider order ID, payment ID, expected integer amount and currency to the local order/booking. Require `status=captured` and `captured=true`. Apply once only if the hold is PENDING, its claims still belong to it and database time is strictly before expiry. Commit CONFIRMED, the applied payment, notification and processed event together. |
| Replayed capture or unordered events | Recognize an already applied payment before testing the current booking state. A repeated capture has one financial effect. An authorization, failure or `order.paid` alone cannot confirm or reverse a capture. A second distinct capture for one order opens a case. |
| Callback arrives before the local order ID is attached | Keep the verified event DEFERRED, retry with backoff after correlation and flag unresolved events for admin review. A crash after the HTTP acknowledgment is recoverable from the inbox. |
| Wrong amount, currency, payment/order identity or missing claims | Retain the observed facts and open a review case. Leave the booking unconfirmed. Investigate an unknown order against the test account before linking it. |
| Captured after expiry or cancellation | Record the capture as unapplied. Expire an overdue PENDING hold and release its claims atomically. Open one refund-review case, even if the inventory has already been sold to someone else. |

The admin checks existing refunds in the test dashboard before issuing a manual refund and records the provider reference on the case. Recovering an order mapping requeues the verified event through the same guards. Resolving a case never directly confirms a booking. Keep card/payment instrument data and raw event bodies out of application storage and logs. [Razorpay payment fields](https://razorpay.com/docs/api/payments/entity/)

## Phase 8 application boundaries

The dashboard reads booking cohorts in one read-only transaction. The unique applied order joins once. Refund flags are checked through EXISTS so more case rows cannot multiply captured revenue. Live account roles determine the reporting scope. No authorization, inventory or reporting decision comes from a cache.

The reviews controller locks the owned booking on creation. The UNIQUE booking key arbitrates retries. Edits re-enter moderation. The admin update and audit row share a transaction. Notification writes share the transaction of the event. One CONFIRMED notice covers payment capture and reservation confirmation. A 30-second poll refreshes the authenticated inbox.

The MVC interceptor uses the matched route and the authenticated ID or direct peer address. Login and registration always use the direct peer. Login also checks a normalized account digest before password verification. Redis Lua expires a counter on first use. A capped in-memory window handles temporary Redis failure. The signed payment webhook is outside the limited routes.

## Runtime and evidence

The [self-contained rehearsal](DEPLOYMENT.md) runs the frontend, API, MySQL 8.4 and Redis with health checks and a persistent database volume. Flyway owns DDL. Hibernate validates the schema on startup. Keep database/cache ports private in a shared deployment. The API exposes a minimal health check and dashboard counts. Monitor the age of the oldest unprocessed event because worker delay can consume the balance of a valid hold. JUnit/Mockito cover individual decisions. Testcontainers verifies MySQL constraints and transactions, including restart and rollback scenarios.

## Azure runtime

The [hosted topology](../README.md#azure-deployment) separates the application subnet from the database subnet. Caddy handles public TLS and NGINX proxies the API on the same origin. Spring Boot reaches the managed database through private DNS and TLS. Redis stays inside the application network. See [the operating guide](AZURE_DEMO.md) for deployment boundaries and [the report](PHASE10B_DEPLOYMENT_REPORT.md) for verified outcomes.

## Release topology

The original Phase 10A API used Java 21, Spring Boot 4.2 and Jackson 3. The framework upgrade preserved V1–V6 and the REST routes. Later releases added V7–V9. Build stages target the builder architecture and copy a JVM archive or static assets into the target runtime. See [ARM evidence](PHASE10A_REPORT.md). The [private rehearsal stack](DEPLOYMENT.md) publishes only Nginx on loopback. It serves the Vite bundle and proxies the API to a non-root JVM. MySQL and Redis use persistent volumes on an internal network. The API retains outbound access for provider calls. This loopback configuration does not expose the application to the internet.

## Phase 10A.2 boundaries

Identity checks the persisted security version and email eligibility on authenticated requests. Recovery uses transactional challenges. Notification records commit with the business operation. A Spring transaction listener schedules SMTP only after commit. Mailpit is the default local transport. The alternative authenticated SMTP transport requires STARTTLS with certificate and hostname checks. Verification and recovery messages, quotation notices, vendor decisions, booking cancellations and combined booking/payment confirmations use the same [after-commit sender](AUTHENTICATION_RECOVERY.md#transactional-messages).

The booking module owns [versioned quotations](CUSTOM_SERVICE_REQUESTS.md). It loads a page and its options in bulk. Acceptance locks the scoped request before entering the existing workshop and slot reservation path. Payment and expiry operate on the resulting ordinary service booking. Requests derive the linked status without another payment state machine.

Payment renders a receipt from an applied capture on demand. Paid cancellation releases inventory in the booking transaction and creates a review case. Administrator decisions serialize on that case. Approval has no financial effect. Only confirmed completion reduces reported net test revenue. The simulated workflow never calls a refund gateway.

## Phase 10A.3 mail delivery

Registration returns a uniform acknowledgement. MySQL still enforces a unique normalized email. Each mail event captures the authenticated actor and servlet peer where present. After commit the sender checks the optional recipient restriction, then reserves [shared Redis quotas](SECURITY.md#outbound-mail-limits) atomically before connecting to SMTP. A failed delivery leaves the business transaction and in-app notice intact. Mailpit and test doubles stay isolated from this external delivery path.
