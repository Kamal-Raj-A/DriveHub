# DriveHub demonstration

Start with the [populated demo](../README.md#docker-quick-start). The following walkthrough is for manual development with a fresh database. Use a separate local Compose project and unique data for a rehearsal. See [local setup](LOCAL_DEVELOPMENT.md) and [administrator initialization](LOCAL_DEVELOPMENT.md#sign-in-and-test-the-three-roles). Use three browser profiles to avoid losing the in-memory session. Use [Mailpit](AUTHENTICATION_RECOVERY.md) to verify each new email before login. Use disposable accounts for password exercises. See the [local review steps](PHASE10A2_TEST_REPORT.md#personal-review).

## Vendor and administrator

1. Register a business with a unique email and a city. Show the pending application. Sign in as admin, open My account and approve the application. Test rejection on a different disposable application.
2. The vendor selects Check approval, then My Fleet → Add car. Use the fields in the [optional example](demo/phase4-car.json) with a unique registration. Leave image URLs empty for a placeholder. Show the private pending listing.
3. In Car listings, the admin selects Pending and Active, checks the vehicle and clicks Approve. Confirm it appears under Explore Cars. A material edit requires moderation again. A price-only edit leaves existing agreements intact.
4. In My Fleet → Availability, choose future dates, enter a reason and block the interval. Check the public quote, then unblock. Never remove another booking’s claim.
5. In My Services → Add service, set a name, workshop location, category, description, ₹10 and 30 minutes. Publish an IST time tomorrow. Try a second overlapping slot for the same vendor and show the conflict. Publish an adjacent time and block that spare slot.

### Reactivate an inactive listing

Create a disposable listing, have an administrator approve it, then deactivate it. Sign in with its owning vendor account. Open My account → My Fleet and locate the vehicle by registration. Check that it is inactive. Complete any edits first. Click **Request reactivation** once and confirm **PENDING · Active**. It is still private. Sign in as admin, open **Car listings**, set approval to PENDING and publication to Active. Match the registration, review the terms and select **Approve**. In a signed-out browser open Explore Cars, clear date and price filters and search by make and city. Confirm the vehicle is visible. A pending inactive listing cannot be approved directly. No direct database edit is needed.

## Customer and payment

1. Register a customer. Search by city, open a vehicle, enter two dates and check availability. Reserve and show the countdown and exclusive return day. In a separate session try the same dates. Cancel the unpaid reservation and show availability returning.
2. With Razorpay Test Mode configured, open Explore Services → View appointments → Select time → Reserve appointment. Check the ₹10 total. Click Pay Now, confirm Test Mode, use simulated Netbanking and choose Success on the demo bank page. Never enter real banking credentials. Wait for CONFIRMED and CAPTURED. Verify Payment history, vendor booking details and admin Payments and reviews. The signed provider lookup works without external webhook delivery.
3. For a separate paid cancellation before start, choose Cancel and request refund review. The admin inspects the provider dashboard and the open case. Record a reference only after verifying a genuine Test Mode outcome. A checkbox records a verified full refund. It does not initiate one.
4. Open the bell, mark one notice read, then mark all. Show the dashboard filters and trend chart. Totals describe simulated transactions.
5. After a confirmed appointment ends, check vendor completion or wait for the worker. On the customer’s completed booking open Review this booking, submit a rating and text. In admin Review moderation, publish with a reason. Check the public average. Edit as the customer, verify the return to pending, and exercise Hide. Never alter the database clock to manufacture a demo.

## Review questions

- How do conflicting transactions serialize? The car or vendor row exists before any claims. A lock on that stable row covers even an empty schedule.
- What if checkout is retried? A customer request key protects booking creation. The payment order is unique per booking. The event ID and applied-order constraints protect delivery and financial effect independently.
- What happens after expiry? The original hold cannot reclaim inventory. A late capture requires reconciliation. Show the [measured experiments](FINAL_TEST_REPORT.md) instead of extrapolating throughput.
