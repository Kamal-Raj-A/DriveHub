# DriveHub REST contract

Base path `/api/v1`. Health, identity, vendor onboarding, car catalog and rental reservations are implemented. Service bookings and shared Razorpay Test Mode payments are implemented. Vendor and admin dashboards, reviews and notifications are implemented. Separate vendor earnings and user administration routes remain design targets. JSON uses camelCase, IDs are opaque strings on the wire, financial amounts are integer paise except for the decimal car listing field dailyPrice, rental dates are `YYYY-MM-DD` and instants are ISO 8601 UTC. Accept the fields defined for the operation. The server supplies the actor, vendor ownership, booking status and payable amount.

Authenticated routes use `Authorization: Bearer <access-token>` over HTTPS. Vendor routes require an active approved vendor and restrict each query to that vendor. Customer routes scope by principal. Public reads enforce publication and vendor eligibility. Car, service, slot and booking lists accept zero-based `page` and `size` (default 20, maximum 100) and return `{items, page, size, totalElements}` with a stable ID tie-breaker. Use allow-listed sort fields.

DTO request bodies have a 256 KiB limit. Signed webhooks have a separate 64 KiB limit. Larger bodies return 413. Sign-in applies both a peer and a normalized-account quota. Checkout order and verification calls share one per-user quota. Exceeding a quota returns 429 with Retry-After in seconds. See [security controls](SECURITY.md).

## Infrastructure

`GET /api/v1/health` is public. It returns `200 {"status":"UP"}` when the API and its infrastructure are healthy, or `503` with a status value otherwise. It omits component details. OpenAPI JSON and Swagger UI are enabled by the development profile.

## Identity and public catalog

| Method and path | Access | Request and success response |
| --- | --- | --- |
| `POST /auth/register` | Public | `{displayName,email,password}` → `202 {message}` for a valid submission, including an existing address. A new account starts with CUSTOMER access pending verification. |
| `POST /auth/login` | Public | `{email,password}` → `200 {accessToken,expiresAt,user}`. Invalid credentials return a generic authentication error. |
| `GET /me` | Signed in | `200 UserView` with current roles and vendor application status. Logout clears the in-memory token in the client. |
| `POST /me/vendor-application` | Customer | `{businessName,city}` → `201 VendorApplication` (PENDING). One application per owner. |
| `GET /me/vendor-application` | Customer | `200 VendorApplication` including the decision or `404` if absent. |
| `GET /cars/filters` | Public | `200 {cities,makes,transmissions}` for catalog controls. |
| `GET /cars` | Public | Filters `city,make,vehicleType,fuel,transmission,seats,minDailyRateMinor,maxDailyRateMinor,startDate,endDate`. Sort by `RECENT`, `PRICE_ASC` or `PRICE_DESC`. Date filters must be paired. `200` page of CarSummary. |
| `GET /cars/{id}` | Public | `200 CarDetail` with vendor display name, published specifications and current rate. |
| `GET /cars/{id}/availability` | Public | Required `startDate,endDate` → `200 {carId,startDate,endDate,available,quoteMinor,currency,unitPriceMinor,quantity}`. A quote describes the current rate. Creation rechecks under lock. |
| `GET /services`, `GET /services/{id}` | Public | Active services from approved vendors with active owners. Filter the list by exact vendor city and category. |
| `GET /service-slots` | Public | Required `serviceId`, optional IST `date`. Page of bookable slots with id, serviceId, label, location, startsAt, endsAt, priceMinor, offered and reserved. |
| `GET /cars/{id}/reviews`, `GET /vendors/{id}/reviews` | Public | `200` page of published reviews. The vendor feed can include both rentals and service appointments. |

### Implemented identity operations

Public registration accepts only the documented DTO fields. Unknown fields such as `role` or `roles` return 400. The public vendor form uses `POST /auth/register/vendor` with `displayName,email,password,businessName,city`. The account and PENDING application commit together. Existing customers can use `POST /me/vendor-application`. `UserView` contains `id,displayName,email,roles,vendorApplicationStatus`. Both signup paths return the same 202 acknowledgement for new and duplicate addresses. Neither returns account data. A duplicate does not change the account, application or password. Pending users can request a fresh code. Four well-formed registration submissions per normalized address per minute are allowed across both paths. Login failures for unknown, disabled and incorrect credentials share a generic 401 response.

Approved vendors can read their own application through `GET /vendor/profile`. Administrators can read up to 100 pending applications in ID order through `GET /admin/vendor-applications` and use `PUT /admin/vendors/{id}/decision` to approve or reject. The queue returns pending applications only. The admin dashboard provides platform totals. Decision rows retain the admin ID, timestamp and reason. An identical repeated decision is idempotent.

Use the login token in Swagger UI's Bearer authorization control. Missing, expired, malformed or invalidly signed credentials return 401. A verified token belonging to a disabled account or a caller lacking the required role returns 403. All protected routes read live authorization state. Logout clears browser memory and private query caches. The API has no refresh or revocation endpoint.

### Car listing operations and date rules

CarInput requires `registration,make,model,year,vehicleType,fuel,transmission,seats,city,pickupLocation,dailyPrice,description,imageUrls`. The API validates decimal INR and stores integer paise. Responses include `dailyPrice` and `dailyRateMinor`. Only fleet and admin responses include registration and review metadata. Image URLs must use HTTPS and are loaded by the browser. Empty image lists use a built-in placeholder.

Deactivate a listing with `DELETE /vendor/cars/{id}` or `DELETE /admin/cars/{id}`. Both return 204 and preserve existing blocks and reservations. Use `GET /admin/cars?status=PENDING&active=true` for a pending queue. A rejection requires a reason. Material edits return a listing to pending review. Price-only edits preserve approval. Deactivated listings remain private until owner reactivation and fresh admin approval.

Date ranges require both endpoints, use an exclusive return date and cover 1–30 days. Public previews return a current quote for an available range. A vendor block conflicts atomically with any existing car-day claim. Unblocking removes only vendor blocks. Redis caches public filter options for 60 seconds with invalidation after listing changes. Search and date quotes read MySQL directly.

## Implemented service catalog

Service lists and slot schedules accept zero-based `page` and `size` (1–100, default 20). The result contains items, page, size and totalElements. Vendor and admin lists include inactive services. Service writes use required fields `name` (150), `description` (1500), `location` (200), `category` (GENERAL, OIL_CHANGE, CAR_WASH, TYRES, BATTERY, INSPECTION or OTHER), `durationMinutes` (5–480), `priceMinor` (100–100000000 paise) and boolean `active`. Responses add id, vendor business name and city. Existing slots keep the terms in force at publication.

## Implemented reservations

All paths below use the existing JWT and live role checks. The customer paths require CUSTOMER, the vendor paths require an approved VENDOR and the admin paths require ADMIN. An inaccessible booking ID returns 404.

| Method and path | Request and response |
| --- | --- |
| `POST /me/bookings/rentals` | Supply `Idempotency-Key` and `{carId,startDate,endDate}`. Returns 201 on creation, 200 for the same normalized request. The key is 1–64 visible ASCII characters without spaces. |
| `GET /me/bookings`, `GET /vendor/bookings`, `GET /admin/bookings` | Scope is the customer, owned inventory or platform respectively. Optional `kind` (SERVICE or RENTAL), `status`, inclusive IST start day `from`, exclusive `to`, zero-based `page`, and `size` (1–100, default 20). Newest first. Returns `{items,page,size,totalElements}`. |
| `GET /me/bookings/{id}`, `GET /vendor/bookings/{id}`, `GET /admin/bookings/{id}` | Snapshot DTO shown below, including vehicle and pickup labels. Overdue PENDING records read as EXPIRED while awaiting cleanup. |
| `PUT /me/bookings/{id}/cancellation` | Empty body. Returns the CANCELLED booking on cancellation or replay. An expired hold returns 409 HOLD_EXPIRED and other ineligible states return 409 INVALID_STATE. |

The availability preview also returns `unitPriceMinor` and `quantity` for the price breakdown. Creation prices the rental under the car lock. Limits are 1–30 days, an exclusive return date and pickup at least 15 minutes after the MySQL decision time. A conflicting date returns 409 RESOURCE_UNAVAILABLE. Changing the request under an existing key returns 409 IDEMPOTENCY_KEY_REUSED. Persistent lock contention returns 503 INVENTORY_BUSY with a Retry-After header. Retry a transient failure using the same key.

## Customer bookings, checkout and reviews

Customer operations use the authenticated account. Payment verification is shared by rental and service bookings.

| Method and path | Input | Success and business outcomes |
| --- | --- | --- |
| `POST /me/bookings/rentals` | `Idempotency-Key` header and `{carId,startDate,endDate}` | `201 BookingView` for a new PENDING hold, `200` for a replay, `409` for an occupied/blocked day. |
| `POST /me/bookings/services` | `Idempotency-Key` and `{slotId}` | Same result contract. One active claim per slot. |
| `GET /me/bookings`, `GET /me/bookings/{id}` | Optional `status,kind` on list | `200` page or BookingView. The detail includes payment progress, deadline and cancellation eligibility. An overdue PENDING hold is displayed as EXPIRED. |
| `PUT /me/bookings/{id}/cancellation` | Empty body | `200 BookingView` for cancellation or repeat cancellation. A paid cancellation opens a case and returns paymentStatus UNDER_REVIEW while the case is open. An expired hold or a confirmed booking past its cutoff returns `409`. |
| `POST /me/bookings/{id}/payment-order` | Empty body | `201` on creation or `200` for an existing usable order. Fields are `state,providerOrderId,keyId,amountMinor,currency,expiresAt`. `202` with state and a Retry-After header for an in-flight/ambiguous intent. An ineligible or expired booking returns `409`. |
| `POST /me/bookings/{id}/payment-verification` | `{razorpay_order_id,razorpay_payment_id,razorpay_signature}` | Owner only. Returns 200 with `disposition` PROCESSED, IGNORED or REVIEW after signature verification and server lookup. Invalid signatures return 401. |
| `GET /me/payments` | Optional `bookingId,page` | Own payment attempts, newest first. Array with up to 25 rows containing booking, provider references, minor amount, currency, provider status and applied flag. |
| `POST /me/bookings/{id}/review` | `{rating,text}` | `201` empty body, review awaiting moderation. Duplicate review or ineligible booking returns `409`. |
| `GET /me/notifications`, `PUT /me/notifications/{id}/read` | Page or empty body | `200` notification page or `204` after idempotently marking an owned item read. |

Scope `Idempotency-Key` to the authenticated customer across both hold routes. Use 1–64 ASCII characters. Store a hash of the normalized booking kind, resource and dates alongside the booking. Repeat the same key after a connection loss to receive the same booking ID and its current state. Different input under the same key returns `409 IDEMPOTENCY_KEY_REUSED`. An inventory conflict rolls back the attempted create. The payment-order route itself uses the one-order-per-booking key. The browser can poll booking detail and repeat the order request for checkout fields.

### Example rental

The client submits this DTO to `POST /me/bookings/rentals` with an opaque `Idempotency-Key`.

```json
{"carId":"42","startDate":"2027-03-10","endDate":"2027-03-12"}
```

A new hold at a daily rate of ₹1,500 returns `201`. The customer pays for two days. Pickup and return are local midnights in `Asia/Kolkata`.

```json
{
  "id": "907",
  "kind": "RENTAL",
  "status": "PENDING",
  "carId": "42",
  "startDate": "2027-03-10",
  "endDate": "2027-03-12",
  "unitPriceMinor": 150000,
  "quantity": 2,
  "totalMinor": 300000,
  "currency": "INR",
  "createdAt": "2027-03-01T09:00:00Z",
  "expiresAt": "2027-03-01T09:15:00Z",
  "vehicle": "Honda City",
  "pickup": "Central station, Pune",
  "paymentStatus": "NOT_STARTED",
  "slotId": null,
  "service": null,
  "startsAt": "2027-03-09T18:30:00Z",
  "endsAt": "2027-03-11T18:30:00Z",
  "canComplete": false,
  "canCancel": true
}
```

A service BookingView uses `service,pickup,slotId,startsAt,endsAt,canComplete` (pickup stores the workshop location) and quantity 1. Derived payment states are NOT_STARTED, PROCESSING, ORDER_READY, FAILED, CAPTURED and UNDER_REVIEW. Customer, vendor and admin booking DTOs include paymentStatus. Read `status` for the booking decision. A cancelled booking may still have money under review.

## Reviews, notifications and dashboards

| Operation | Contract |
| --- | --- |
| `PUT /vendor/cars/{id}/reactivation` | Approved owner only, empty body. Returns active PENDING listing. Already active 409, inaccessible 404. |
| `GET /me/reviews`, `GET /admin/reviews`, `GET /cars/{id}/reviews`, `GET /services/{id}/reviews`, `GET /vendors/{id}/reviews` | Zero-based page of 10. Returns items, totalElements and average (null if empty). Public rows include only published reviews and omit booking references. Optional admin state filter. |
| `PUT /me/reviews/{id}` | Same body as submission. Rating 1–5, nonblank text up to 2000 characters. 204, resets to PENDING. Admin moderation requires a nonblank reason up to 500 characters and returns 204. |
| `GET /me/notifications?page=0`, `PUT /me/notifications/read` | Authenticated inbox. Returns 20 items with id, message, destination, createdAt and read, plus global unread count. PUT marks all owned notices read and returns 204. |
| `GET /vendor/dashboard`, `GET /admin/dashboard` | Scoped counts, statuses and trend. Optional inclusive IST from and to creation dates. Gross captured, Confirmed refunds, Net revenue and Pending refund review are integer paise. The trend lists up to 90 most recent booking dates with applied payments, oldest first. Totals cover the entire filter period. |
| Booking lists | `upcoming=true` restricts to future starts, nearest first. Combine with status and kind. |

## Vendor operations

| Method and path | Request and result |
| --- | --- |
| `GET /vendor/cars`, `POST /vendor/cars` | Page owned cars or submit CarInput → `201` PENDING listing. |
| `GET /vendor/cars/{id}`, `PUT /vendor/cars/{id}` | Inspect or replace the editable fields with CarInput. Material specification changes return it to PENDING. Price-only edits apply to new bookings. Withdrawal preserves existing agreements. |
| `GET /vendor/cars/{id}/calendar` | `startDate,endDate` → days marked FREE, BLOCKED or BOOKED, including active holds. |
| `POST /vendor/cars/{id}/blocks` | `{startDate,endDate,reason}` → `201` on blocking the entire range, `409` on collision. End date is exclusive. |
| `DELETE /vendor/cars/{id}/blocks` | Query `startDate,endDate` → `204`. Remove vendor blocks in the range, leaving customer claims intact. |
| `GET /vendor/services`, `GET /vendor/services/{id}`, `POST /vendor/services`, `PUT /vendor/services/{id}` | List, read, create (201) or replace owned service. Set active false to deactivate. |
| `GET /vendor/service-slots`, `POST /vendor/service-slots` | Page owned slots by serviceId and optional IST date or publish `{serviceId,startsAt}` → 201 with id. Supply a whole-minute ISO instant at least 15 minutes ahead. End and price are server-derived. Overlap returns 409. |
| `PUT /vendor/service-slots/{id}/block` | Empty body. Withdraw an unclaimed slot (204). Claimed slots return 409. Publish a new slot to reschedule. |
| `PUT /vendor/bookings/{id}/completion` | Empty body. Owned confirmed appointment after its end or replay (200), ineligible (409), inaccessible (404). |
| `GET /vendor/bookings`, `GET /vendor/bookings/{id}` | Filter owned resources' bookings by `kind,status,from,to`. Return a page or detail with operational fields. |

## Administration

| Method and path | Request and result |
| --- | --- |
| `GET /admin/services` | ADMIN only. Page all services with city and category filters. |
| `GET /admin/vendor-applications`, `PUT /admin/vendors/{id}/decision` | Read up to 100 pending applications or submit `{decision,reason}` with APPROVED/REJECTED. Approval grants the vendor role in the same transaction. |
| `GET /admin/cars`, `PUT /admin/cars/{id}/decision` | Page listings or approve/reject a submitted listing with the same decision DTO. |
| `GET /admin/bookings`, `GET /admin/bookings/{id}` | Page by status, kind and start day range, or inspect a booking with payment status. |
| `GET /admin/payments`, `GET /admin/payment-cases` | Payments accept optional `bookingId,page`. Cases accept `state=OPEN|RESOLVED,page`. Both return arrays of up to 25 rows. |
| `POST /admin/payment-cases/{id}/reconcile` | `202` to retry provider correlation using the stored receipt/identifiers. A recovered mapping requeues verified events. |
| `PUT /admin/payment-cases/{id}/resolution` | `{reference,note,refundConfirmed?}` → `204` with the operator and decision retained in the case. Reference and note are required. Only a PAID_CANCELLATION case accepts refundConfirmed=true. Replaying the same resolution is safe. |
| `GET /admin/reviews`, `PUT /admin/reviews/{id}/moderation` | Page by moderation state or submit `{state,reason}` with PUBLISHED/HIDDEN. |
| `GET /admin/dashboard` | `from,to` → booking counts by state, applied captured amounts, open payment cases and pending approvals. Use transaction facts and label time windows. |

Admin decision writes return the updated DTO with `200` unless specified. Use projections to limit customer and vendor personal information to what each operation needs.

## Razorpay webhook and errors

`POST /api/v1/webhooks/razorpay` accepts the raw body, `X-Razorpay-Signature` and `X-Razorpay-Event-Id`. Authenticate with the dedicated Test Mode webhook secret. Return `204` after committing a verified event to the replayable inbox or recognizing a durable duplicate. Record a conflicting digest as a case and preserve the first event. Return `400` for a missing event ID or malformed signed payload, `401` for an invalid/missing signature and `503` for temporary storage failure. Known orders are processed in the receiving transaction. Unknown orders enter a durable retry queue. Requests exceeding 64 KiB return 413. Only payment.captured and payment.failed are processed. The browser may submit a signed checkout response for server-side provider lookup. A client response alone cannot confirm the booking. [Webhook decision table](ARCHITECTURE.md)

Application errors use `application/problem+json` with a stable code and safe detail. The central handler includes a request ID and omits rejected values. An inventory conflict can return the following body.

```json
{"status":409,"title":"Conflict","code":"RESOURCE_UNAVAILABLE","detail":"These dates are no longer available.","requestId":"d7b5ed76-7041-4d7f-93b3-6de7349458aa"}
```

| HTTP | Stable meaning |
| --- | --- |
| 400 | `VALIDATION_ERROR` for missing keys, invalid ranges, illegal field values or unsupported filters |
| 401 / 403 | `UNAUTHENTICATED` for missing/invalid authentication. `FORBIDDEN` for insufficient role or a disabled account. |
| 404 | `RESOURCE_NOT_FOUND` or `NOT_FOUND` for an unknown resource or one outside the caller's ownership/visibility |
| 409 | `RESOURCE_UNAVAILABLE`, `IDEMPOTENCY_KEY_REUSED`, `HOLD_EXPIRED` or `INVALID_STATE`. A new selection uses a new booking key. |
| 413 | `BODY_TOO_LARGE` for oversized DTO or webhook input |
| 429 | `RATE_LIMITED` with `Retry-After` |
| 503 | `INVENTORY_BUSY` for lock contention, `PAYMENT_RETRY` for transient payment errors, `PAYMENTS_UNAVAILABLE` for disabled checkout |

The development profile exposes generated OpenAPI at `/v3/api-docs` and Swagger UI at `/swagger-ui/index.html`.

## Account security, workshops and aftercare

All paths below use /api/v1. Registration now requires email verification before sign-in. Correct credentials for a PENDING account return 403 VERIFY_EMAIL. No token is issued by registration, verification or recovery. A 202 or 204 acknowledges the local request. Mail is asynchronous, so these responses do not establish SMTP acceptance. The recovery response is uniform regardless of eligibility or transport failure.

| Method and path | Caller and contract |
|---|---|
| POST /auth/verify | Public, email and six-digit code as strings → 204. Incorrect, expired or exhausted challenges return 400. |
| POST /auth/resend | Public, email → 204. A cooldown can prevent another delivery. |
| POST /auth/forgot-password | Public, email → 200 with a uniform message. |
| POST /auth/reset-password | Public, token, password and confirm → 204. |
| POST /me/password | Signed in, current, password and confirm → 204. |
| GET /checkout | Public, returns available as a boolean. No credentials or external connectivity check. |
| GET /workshops, GET /vendor/request-options | Eligible workshops for the form and the signed-in vendor’s candidate appointments respectively. |
| POST /me/requests | Customer, reference (UUID), vendorId, make, model, optional year, preferred (ISO local date), description → 201. Reuse the same reference for retries. |
| GET /{me, vendor, admin}/requests | Choose one role prefix. Optional status, workshop, reference and zero-based page. Scoped request list with quote options. |
| PUT /vendor/requests/{id}/quote | Owner, version, service, minutes (5–480), labour and parts in integer paise, slots (1–6 IDs), expires (instant) → 204. Server total is INR 1 to 1,000,000. |
| POST /{me, vendor}/requests/{id}/decision | version and action. Vendor REVIEW or REJECT (reason required for rejection). Customer CANCEL, DECLINE or ACCEPT with slot. Returns bookingId or null. Stale decisions can return 409. |
| GET /admin/requests/{ref}/history | Administrator, chronological request decisions by UUID. |
| GET /me/bookings/{id}/receipt | Customer owner, applied capture required. Returns a no-store PDF attachment. |
| POST /me/bookings/{id}/refund | Customer owner, reason (1–500 characters) → 204. Cancels eligible paid booking and opens full simulated refund review. |
| GET /me/refunds, GET /admin/refunds | Own or platform queue with zero-based page. |
| GET /admin/refunds/{id}, PUT /admin/refunds/{id} | Read audit events or submit stage and note → 204. APPROVED or REJECTED follows REQUESTED. Only APPROVED permits REFUNDED. |

See [recovery](AUTHENTICATION_RECOVERY.md) and [service requests](CUSTOM_SERVICE_REQUESTS.md). Auth quotas can return 429. Resolve a quote conflict by reading the latest state before retrying.
