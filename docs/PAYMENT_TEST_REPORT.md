# Rental payment verification

## What authorizes a confirmation

DriveHub checks the price and customer from the stored rental before creating a local payment intent. One booking has one order row. Only the transaction that inserts that row may call Razorpay's create endpoint. The insert commits first. A second short transaction attaches the returned order after checking receipt, amount and INR currency. Concurrent callers receive the same READY order or HTTP 202 while it is being prepared.

The browser loads Standard Checkout with the backend's Test Mode key ID, order ID and price. On callback, the server computes HMAC-SHA256 over the **stored** order ID, a pipe character and the reported payment ID using the API secret. It compares the digests in constant time, then fetches the payment from Razorpay and checks the returned IDs. A signed callback for an authorized payment leaves the rental pending. [Checkout signature](https://razorpay.com/docs/payments/payment-gateway/web-integration/standard/integration-steps/) · [Fetch a payment](https://razorpay.com/docs/api/payments/fetch-with-id/)

Incoming webhooks use a separate secret. DriveHub limits the body to 64 KiB and verifies the HMAC on its original bytes before parsing JSON. It retains the digest, event ID and fields needed for replay. Known orders are processed before HTTP 204. A new, unmatched event commits as DEFERRED with a review case. Reusing an event ID with different signed bytes preserves the first event and raises a separate case. [Webhook validation](https://razorpay.com/docs/webhooks/validate-test/)

## Atomic effects and recovery

| Condition | Committed result |
| --- | --- |
| Verified capture for an eligible hold | Lock the event when present, then car, booking, calendar claims, order and payment. Recheck amount, currency, capture status, claim ownership and the DB deadline. Confirm the booking, write its notification, apply the payment and record the event decision in one transaction. |
| Duplicate event or different events about one payment | The inbox key deduplicates delivery. The unique provider payment ID and unique applied order ID deduplicate money across callbacks, webhooks and recovery. A later failure leaves an applied capture intact. |
| Deadline reached, hold cancelled, claims lost or additional capture | Preserve the observed capture as unapplied and open a keyed review case. Released rental days can belong to a replacement booking. |
| Paid cancellation before pickup | Release the owned claims, preserve the applied financial record and open one manual refund case. An admin records a dashboard reference and resolution. Case resolution acknowledges a review and does not issue a refund. |
| Timeout or crash during order creation | Retain the original intent and receipt. Look up that receipt and attach only one exact matching order. No second create is sent. For a mapped order, fetch its payments and pass them through the same capture ledger. |

The worker takes at most ten due orders per scan. A conditional update claims a polling window before any network call. The default 30-second sweep and up to 60 scheduled polls bound provider work. Unmatched events retry at one-minute intervals before entering review. A subsequent mapping or an admin reconciliation request can resume processing. Unknown orders and exhausted or ambiguous lookups remain available for review. The gateway uses Java's HTTPS client with redirects disabled, a three-second connect timeout and an eight-second request timeout by default. [Order lookup by receipt](https://razorpay.com/docs/api/orders/fetch-all/) · [Payments for an order](https://razorpay.com/docs/api/orders/fetch-payments/)

## Measured webhook contention

Fifty Java virtual threads waited on a start barrier and then sent the same signed raw payload and event ID through MockMvc, Spring Security and independent MySQL transactions. This test used an isolated MySQL 8.4 container, a deterministic gateway double and separate test signing keys. It queried the committed database after all calls returned.

| Measurement | Actual |
| --- | ---: |
| Simultaneous deliveries / HTTP 204 acknowledgements | 50 / 50 |
| Unexpected responses | 0 |
| Processed inbox rows | 1 |
| Applied financial effects / payment records | 1 / 1 |
| CONFIRMED notifications | 1 |
| Rental days retained / duplicate days | 2 / 0 |

A separate race submitted eight distinct signed event IDs and a verified checkout callback for the same payment. The confirmed reservation survived a subsequent failed event. A second captured payment for the order went to review. A MySQL test trigger interrupted the confirmation notice write: the payment, booking transition and event receipt rolled back, and retry succeeded.

## Build evidence · 12 December 2026

Final workspace Maven verification passed all 32 tests (19 existing and 13 payment tests), with zero failures, errors or skips. The signed delivery checks used the real HTTP controller via MockMvc and real MySQL, with no external gateway calls. The clean frontend install, lint, TypeScript check and production build passed. The earlier 100-customer rental race again produced one reservation and 99 conflicts. The recovery tests exercised an event received before order mapping, exhausted inbox retries, digest collisions, uncertain provider creation, missed callbacks, exact expiry and replacement inventory.

## Razorpay Test Mode acceptance · 13 December 2026

Chrome ran the Vite production bundle against the verified Java package and a disposable localhost Compose project. The test created a vendor, approved the vendor and listing, and reserved a one-day ₹10 rental through the normal API. Earlier browser attempts timed out before completing payment. The successful run used a fresh reservation.

| Step | Observed result |
| --- | --- |
| My Bookings → Pay Now | The server returned HTTP 201 and a READY order for 1,000 paise with a Test Mode key. |
| Hosted Standard Checkout | Razorpay opened on its official domain. The tester selected Netbanking, Canara Bank and Success on the simulated bank page. |
| Server verification | The signed callback and provider payment lookup returned HTTP 200 with `PROCESSED`. The booking became `CONFIRMED`. |
| Customer, vendor and admin views | Payment history showed an applied capture. The vendor booking reported `CAPTURED`. The admin API returned exactly one applied capture for this order and amount. |
| External webhook | The 50-delivery result used locally signed requests. The [Azure endpoint](PHASE10B_DEPLOYMENT_REPORT.md) was configured later. Provider-originated delivery still requires independent verification. |

The temporary application, containers and volumes were removed after verification. The simulated merchant transaction can be inspected in Razorpay Test Mode. The localhost booking belonged to the disposable database.

## Reproduce locally

Use Java 21, a running Docker engine and the Maven wrapper. From `backend/` in PowerShell:

```powershell
.\mvnw.cmd -B -ntp verify
.\mvnw.cmd -B -ntp '-Dtest=PaymentIntegrationTest' test
.\mvnw.cmd -B -ntp '-Dtest=PaymentIntegrationTest#fiftyConcurrentDeliveries' test
```

Use `./mvnw` on Linux/macOS. The stress case prints `WEBHOOK_STRESS` and fails on any count mismatch. Automated tests run without merchant credentials or external payment requests. From `frontend/` run `npm ci`, `npm run lint`, `npm run typecheck` and `npm run build`. For real provider acceptance, use the [Test Mode payment and webhook walkthrough](LOCAL_DEVELOPMENT.md#make-a-razorpay-test-mode-payment).

## Environment and scope

The existing developer database upgraded from V2 to V4 with successful history entries for V1–V4. Fresh Testcontainers databases also applied V4. Git confirmed the original V1–V3 migrations match checkpoint `8764d5c`. The root `.env` is ignored and untracked. Source and built frontend scans found zero matches for the configured credentials. The local contention result measures database integrity within one application process. External webhook delivery requires a separately approved HTTPS endpoint.

## Release follow-up

This report preserves the original milestone evidence. See [final verification](FINAL_TEST_REPORT.md) for the Phase 9 regression, V6 migration and hosted Test Mode service payment. The [Phase 10A report](PHASE10A_REPORT.md) covers the current framework and CI results.

## Phase 10A.2 additions

The earlier review environment intentionally disabled Razorpay. The unavailable message for reservation 26 did not establish a failed charge. The isolated replacement loads only the four backend Test Mode settings from the approved payment configuration. The public availability endpoint returned true. A setting check cannot authenticate a key against the provider.

Only an enabled configuration with a test-prefixed alphanumeric key ID and both secrets permits provider operations. Use the [manual checkout procedure](LOCAL_DEVELOPMENT.md#make-a-razorpay-test-mode-payment) separately for a rental, a catalog service and an accepted quotation. Where available use the [test UPI identities](https://razorpay.com/docs/payments/payments/test-upi-details/) success@razorpay or failure@razorpay. Otherwise use [test cards](https://razorpay.com/docs/payments/payments/test-card-details/) or mock netbanking. Never use actual payment credentials. Inspect the resulting server status after dismissal or failure and retry only within an active hold.

[Apache PDFBox](https://pdfbox.apache.org/download.html) renders a marked test document with a stable DH-T identifier derived from the applied payment. It is not a tax invoice. Use the customer’s booking or payment history to download it. Eligible paid cancellation creates a full simulated REQUESTED case. Admin records a reason and either REJECTED or APPROVED. Only a later REFUNDED confirmation affects net revenue. Keep manual reconciliation for exceptional provider evidence. Never process the same case through both paths.

[Local verification](PHASE10A2_TEST_REPORT.md) used gateway doubles and synthetic history. No Razorpay order was sent during this review.
