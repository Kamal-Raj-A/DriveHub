# DriveHub – Car Rental & Service Booking Platform

DriveHub connects customers with independent rental fleets and service workshops. Its Java and React application uses MySQL transactions to prevent double-booking and verifies Razorpay captures on the server before confirming a reservation.

**Local Phase 10A.2** · [customer experience verification](docs/PHASE10A2_TEST_REPORT.md) and [transactional email checks](docs/PROGRESS.md#transactional-email--local-review) on top of the published 52-test baseline at add25b8. The [earlier workflow](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49493680981) covered 48 tests. New code awaits publication approval and remote CI. Review the [security assessment](docs/SECURITY.md) before hosting. Public deployment and provider-delivered webhook verification remain pending.

New accounts use [email verification and password recovery](docs/AUTHENTICATION_RECOVERY.md). Explore Services → OTHER opens [workshop quotations](docs/CUSTOM_SERVICE_REQUESTS.md). Payment history provides PDF test receipts and simulated refund tracking. About and Contact provide demo guidance and support.

![DriveHub home with car search and live service listings](docs/screenshots/landing.png)

[Run locally](#local-development) · [Demo guide](docs/DEMO_GUIDE.md) · [Deployment](docs/DEPLOYMENT.md) · [Release tests](docs/FINAL_TEST_REPORT.md) · [Security migration](docs/PHASE10A_REPORT.md) · [Security](docs/SECURITY.md)

## The problem

Two customers can see the same available car, and a payment can arrive after a hold expires. DriveHub serializes decisions about each resource, records the agreed price and separates a successful payment from the right to occupy inventory.

## Marketplace and dashboards

Open My account for customer activity, vendor metrics or platform monitoring. The bell shows booking and business updates. Completed bookings accept one review. Admins publish or hide reviews with a reason. An inactive car stays private until its owner requests reactivation in My Fleet and an admin approves it again.

[Phase 8 verification and operating notes](docs/PHASE8_TEST_REPORT.md) cover Test Mode analytics, Redis limits, upgrade checks and dependency findings. The landing page uses an original DriveHub vector illustration in `frontend/public/coast.svg`. Featured listings and workshop services come from the API.

**Payments and service appointments.** Customers can pay for an appointment or rental through hosted Checkout and see the verified result in My Bookings and Payment history. Admins can inspect captures, reconcile uncertain orders and record manual refund reviews. See the [payment verification report](docs/PAYMENT_TEST_REPORT.md).

## Three roles, one reservation lifecycle

1. An administrator approves a vendor and its car listing. The vendor publishes prices, blocks maintenance dates and offers service appointments.
2. A customer selects dates or a service slot. The API snapshots the price and holds the inventory for 15 minutes. A rental from 10 to 12 March consumes the 10th and 11th. Another customer can pick up the car on the 12th.
3. The backend creates a Razorpay Test Mode order. Checkout returns the customer to a booking status screen. A verified capture can confirm an eligible hold. An expired hold makes its inventory available to the next customer.
4. Customers can cancel eligible bookings or review completed ones. Vendors see their bookings, applied captures and confirmed refunds. Administrators can trace each payment decision and resolve exceptions.

## Technology stack

| Layer | Choices |
| --- | --- |
| Browser | React, TypeScript, Vite, Tailwind CSS, shadcn/ui, React Router, TanStack Query and Recharts |
| API | Java 21, Spring Boot 4.2.0, Maven Wrapper, Spring Security, JWT, Spring Data JPA, Hibernate, Bean Validation, MapStruct and springdoc OpenAPI/Swagger UI |
| Persistence | MySQL 8.4 with InnoDB, schema changes through Flyway, Redis for caching and rate limiting |
| Integration and delivery | Razorpay Test Mode, Docker Compose, JUnit Jupiter, Mockito, Testcontainers and GitHub Actions CI |

One backend deployment gives a booking, its inventory claims and its payment decision a shared transaction boundary. MySQL holds the durable facts. Redis can restart without losing a reservation. See the transaction and failure examples in the [architecture](docs/ARCHITECTURE.md).

## How the system works

```mermaid
flowchart LR
  UI[React SPA] --> Edge[Nginx or Vite proxy]
  Edge --> API[Spring Boot modular monolith]
  API --> DB[(MySQL 8.4)]
  API --> Cache[(Redis)]
  API -->|Orders and capture lookup| RP[Razorpay Test Mode]
  RP -. Signed webhook via approved HTTPS ingress .-> API
```

A rental locks its car and claims each occupied date, excluding the return day. A service locks the vendor before the slot and checks interval overlap across the whole bay. Unique claim keys defend against duplicate ownership. A cancellation or expiration releases only that booking’s claims in the same transaction. Retrying a request with the same customer, key and inputs returns the original booking.

Checkout runs outside inventory transactions. A raw-body signed webhook or an authenticated provider lookup supplies capture evidence. The backend validates the order, amount, currency, status, deadline and claims. Event IDs deduplicate deliveries. One applied payment per order protects the financial effect even if another event ID arrives. Late captures go to manual review.

### Measured results

| Single-process experiment | Observed outcome |
| --- | --- |
| 100 requests racing for one rental | 1 creation, 99 conflicts |
| 50 requests racing for one appointment | 1 creation, 49 conflicts |
| 50 simultaneous signed deliveries | 50 acknowledgements and 1 applied payment |
| 2 concurrent review submissions | 1 creation and 1 conflict |
| 8 HTTP requests against the packaged API via Vite | 1 creation and 7 conflicts |

The owner verified a ₹7,499.64 Test Mode rental capture. The isolated release check verified a ₹10 Test Mode service capture. Neither result proves external webhook delivery. The first four checks use MockMvc and disposable MySQL. These are correctness checks, not throughput estimates. [Test Mode service confirmation](docs/screenshots/confirmed.png) and [applied payment](docs/screenshots/payment.png) show the ₹10 hosted checkout result.

### Interface tour

| Customer | Operations |
| --- | --- |
| [Cars](docs/screenshots/cars.png) · [Vehicle details](docs/screenshots/vehicle.png) · [Rental](docs/screenshots/rental.png) | [Vendor dashboard](docs/screenshots/vendor.png) |
| [Services](docs/screenshots/services.png) · [Appointment](docs/screenshots/appointment.png) | [Admin analytics](docs/screenshots/admin.png) |
| [Customer dashboard](docs/screenshots/customer.png) · [Notifications](docs/screenshots/notifications.png) · [Reviews](docs/screenshots/reviews.png) | [Guided demo](docs/DEMO_GUIDE.md) |

## Project guide

| Document | What to look for |
| --- | --- |
| [Requirements](docs/SRS.md) | Role permissions, MVP policies and measurable acceptance criteria |
| [Architecture](docs/ARCHITECTURE.md) | Module ownership, lock order, webhook flow and recovery |
| [Database design](docs/DATABASE_DESIGN.md) | Relationships, keys, constraints and query indexes |
| [API contract](docs/API_CONTRACT.md) | Routes, DTOs, error codes and client retry behaviour |
| [Project Implementation Roadmap](docs/IMPLEMENTATION_ROADMAP.md) | Ten engineering milestones, their dependencies and verification evidence |
| [Progress](docs/PROGRESS.md) | Verified tool versions, blockers and phase-by-phase checklist |

## Try the catalog locally

1. Create a vendor account and approve its vendor application using the administrator setup below.
2. Sign in as the vendor and open [My Fleet](http://127.0.0.1:5173/vendor/fleet). Create a car with the form, or send the [optional development vehicle](docs/demo/phase4-car.json) to the vendor create route in Swagger. Use a unique registration on repeat runs. Empty image lists use DriveHub's built-in placeholder.
3. Sign in as the administrator and approve the pending car in [Car listings](http://127.0.0.1:5173/admin/cars). Open [Explore Cars](http://127.0.0.1:5173/cars) in a guest tab and check its availability.
4. In My Fleet, block dates for that car. The return date is exclusive. Repeat the preview after unblocking to see the change.

Use local development accounts and a disposable database for the demo.

## Try a service appointment

1. With the local stack running, sign in as an approved vendor. Open **My Services → Add service**, enter a location, duration and price in rupees, then save. Publish a time tomorrow in IST. Use another service to try an overlapping time and check the conflict.
2. Sign in as a customer. Open **Explore Services**, filter by vendor city or category, choose **View appointments**, select a time and reserve. Check the exact slot terms before payment. Use **Pay Now** in Test Mode or cancel the hold and verify that the time returns.
3. Use **Vendor bookings → Services** to inspect payment status. Confirmed appointments complete after their end through the worker or the vendor completion button. Admins can check **Service catalog**, **Platform bookings** and **Payments and reviews**.

See the [service test report](docs/SERVICE_BOOKING_TEST_REPORT.md) for concurrency evidence and scope.

## Try a rental reservation

1. Publish a car using the catalog steps above. Sign in with a customer account. On **Explore Cars**, open the listing, choose future pickup and return dates and select **Check dates**. Pickup is midnight in Kolkata and must allow the full 15-minute payment window.
2. Select **Reserve car** to hold the quoted dates. The details screen shows the agreed rate, total and countdown. Open **My Bookings** to return to it.
3. In a second customer session, check the same dates. For a conflict demonstration, preview in both sessions before the first customer reserves. The second submission returns an availability conflict.
4. Cancel the unpaid booking or let its deadline pass, then recheck availability. Use **Fleet bookings** as the vendor or **Platform bookings** as the admin to inspect its history.

The [booking test report](docs/BOOKING_TEST_REPORT.md) includes the reproducible contention test and database assertions.

## Make a Razorpay Test Mode payment

1. Keep the existing root `.env`. The backend reads `RAZORPAY_ENABLED=true`, `RAZORPAY_KEY_ID` (prefix `rzp_test_`), `RAZORPAY_KEY_SECRET` and `RAZORPAY_WEBHOOK_SECRET` at startup. The latter two values stay on the server. Restart the backend after configuration changes. From the root, `git check-ignore -v .env` should name the ignore rule and `git ls-files -- .env` should produce no entries.
2. Start MySQL, Redis, Mailpit, the Java API and Vite using **Local development** below. In the Razorpay Test Mode dashboard, use automatic payment capture for this demonstration. Publish a car through the vendor and admin flows above.
3. Sign in as a customer, reserve a future rental and open **My Bookings → reservation → Pay Now** before the countdown expires. Verify the amount and Test Mode indicator in Razorpay Checkout.
4. In hosted Checkout select **Netbanking**, choose a listed bank and select **Success** on Razorpay's mock bank page. Return to DriveHub. The backend verifies the signed callback and fetches the payment from Razorpay. **CONFIRMED** appears only when the captured amount, order, currency, inventory and deadline match. If capture is still pending, keep the booking open or return from My Bookings. [Razorpay Standard Checkout and test payment methods](https://razorpay.com/docs/payments/payment-gateway/web-integration/standard/integration-steps/)
5. Open **Payment history** to see the capture applied to the reservation. To exercise refund review, cancel a confirmed future booking before pickup and open **Payments and reviews** as an admin. Use **Simulated refunds** to approve or reject with a reason. Record completion separately. No funds move.

### Configure external delivery when an HTTPS deployment is available

1. After separate approval, use [the restricted staging route](docs/DEPLOYMENT.md) for the webhook POST only. Keep the application private. Configure the same Test Mode merchant credentials and dedicated webhook secret there. Local checkout can verify payment via outbound provider calls while incoming delivery is pending.
2. In the Razorpay dashboard select **Test Mode → Accounts & Settings → Website and app settings → Webhooks → Add New Webhook**. Enter `https://<your-staging-host>/api/v1/webhooks/razorpay`. Enter the same value configured as `RAZORPAY_WEBHOOK_SECRET` in the secret field.
3. Select **payment.captured** and **payment.failed**, set the alert email, save and enable the webhook. Preserve the raw request bytes and both signature and event-ID headers at the HTTPS ingress. [Razorpay webhook setup](https://razorpay.com/docs/webhooks/setup-edit-payments/)
4. Make a new Test Mode payment against that staging instance. With browser verification blocked and provider polling deferred, verify HTTP 204 at ingress and a matching provider delivery. Compare the booking, applied payment and confirmation notice in DriveHub. Re-deliver an event if offered and verify that the counts stay at one. [Razorpay webhook validation](https://razorpay.com/docs/webhooks/validate-test/)

## Sign in and test the three roles

Mailpit is the default local inbox. For a private test with a real address follow [Gmail SMTP setup](docs/AUTHENTICATION_RECOVERY.md#private-gmail-setup). Both modes use HTML and plain text. SMTP requires authenticated STARTTLS and never falls back to the local catcher.

- Open [customer registration](http://127.0.0.1:5173/register) to create a CUSTOMER. Enter the latest code from [local Mailpit](http://127.0.0.1:8025/) and sign in. Open [sign in](http://127.0.0.1:5173/login) after signing out or reloading the page.
- Open [vendor registration](http://127.0.0.1:5173/register/vendor) in another browser session. Verify the email, then sign in. The business application starts PENDING. An admin can review it under Pending vendor applications. After approval choose **Check approval** on the applicant's screen, or sign in again. The vendor retains customer access.
- To initialize an administrator locally, stop the running API and use the development profile with the operator settings below. Keep these credentials private. Repeating bootstrap for the same admin email preserves its password. A collision with an ordinary account fails startup.

From the workspace root, in a PowerShell session with JDK 21:

```powershell
$env:DEV_ADMIN_ENABLED = 'true'
$env:DEV_ADMIN_EMAIL = Read-Host 'Development admin email'
$env:DEV_ADMIN_PASSWORD = [Net.NetworkCredential]::new('', (Read-Host 'Development admin password' -AsSecureString)).Password
Set-Location backend
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=dev'
```

For a new administrator, select **Verify email**, enter the address and use the latest Mailpit code before signing in. After initialization, stop the API and clear the three process variables with `Remove-Item Env:DEV_ADMIN_ENABLED,Env:DEV_ADMIN_EMAIL,Env:DEV_ADMIN_PASSWORD` before starting it normally. Bootstrap is disabled by default.

### Signing key and sessions

On first setup, assign `JWT_SIGNING_SECRET` a cryptographically random Base64 value with at least 32 decoded bytes in the ignored root `.env`. With PowerShell 7, run this from the project root after copying the template to fill the empty key without displaying it.

```powershell
$path = (Resolve-Path .env).Path
$config = [IO.File]::ReadAllText($path)
if ($config -match '(?m)^JWT_SIGNING_SECRET=\r?$') {
    $bytes = [Security.Cryptography.RandomNumberGenerator]::GetBytes(48)
    $key = [Convert]::ToBase64String($bytes)
    [IO.File]::WriteAllText($path, ($config -replace '(?m)^JWT_SIGNING_SECRET=\r?$', ('JWT_SIGNING_SECRET=' + $key)))
}
```

Passwords require at least 15 Unicode characters and at most 72 UTF-8 bytes. BCrypt uses cost 12. HS256 access tokens expire after 900 seconds by default. `JWT_TTL_SECONDS` accepts 1–3600 seconds. The browser keeps the token in memory and clears the private query cache on sign-out. Reload, logout and expiry require a fresh login. A token copied before logout stays valid until its expiry unless a password change, reset or account restriction revokes access. Each protected request checks current roles and vendor approval in MySQL.

## Docker deployment

For the full stack follow [deployment and recovery](docs/DEPLOYMENT.md). With a private environment file ready, run `docker compose --env-file /path/to/private.env -f compose.deploy.yml up -d --build --wait`. The default address is http://127.0.0.1:8090. Only the web proxy publishes a loopback port.

## Environment

| Variables | Purpose |
| --- | --- |
| MYSQL_DATABASE, MYSQL_USER, MYSQL_PASSWORD, MYSQL_ROOT_PASSWORD, MYSQL_PORT | Development schema, app and database administrator credentials, host binding |
| REDIS_PORT, REDIS_PASSWORD | Development cache port and password |
| JWT_SIGNING_SECRET, JWT_TTL_SECONDS | Private Base64 signing key and token lifetime |
| DEV_ADMIN_ENABLED, DEV_ADMIN_EMAIL, DEV_ADMIN_PASSWORD | Optional development bootstrap only |
| RAZORPAY_ENABLED, RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET, RAZORPAY_WEBHOOK_SECRET | Optional Test Mode checkout and signed delivery |
| WEB_PORT | Deployment loopback port |

## Local development

Use JDK 21, Node 22.12 or later in the 22.x line, npm, Docker Engine and the Docker Compose plugin. Set `JAVA_HOME` to your JDK 21 directory. Verify with `java -version`, `node --version`, `docker info` and `docker compose version`. Maven runs through the repository wrapper.

### Linux and macOS

From the repository root, create the local settings file only if absent.

```sh
test -e .env || cp .env.example .env
```

Set separate MySQL user, MySQL root and Redis passwords. Generate a private Base64 signing key using a password manager with at least 32 random bytes. Set `JWT_SIGNING_SECRET` and leave payments disabled for initial startup. Run each line from the root in a separate terminal.

```sh
docker compose up -d --wait
(cd backend && sh mvnw spring-boot:run -Dspring-boot.run.profiles=dev)
(cd frontend && npm ci && npm run dev)
```

### Windows with PowerShell 7

From the workspace root, copy `.env.example` to `.env` on first setup. Fill the three empty database and Redis password fields with separate private values and generate the signing key as described above. Set `MYSQL_PORT=3307` if 3306 cannot be bound. The API and Compose both read the same file.

```powershell
if (!(Test-Path -LiteralPath .env)) { Copy-Item -LiteralPath .env.example -Destination .env }
# Edit .env before starting containers.
docker compose up -d --wait
docker compose ps
```

From the root in a second PowerShell window with Java 21 selected:

```powershell
Set-Location backend
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=dev'
```

From the root in a third PowerShell window:

```powershell
Set-Location frontend
npm.cmd ci
npm.cmd run dev
```

- [Frontend](http://127.0.0.1:5173) displays live API status in development.
- [API health](http://127.0.0.1:8080/api/v1/health) and [proxied health](http://127.0.0.1:5173/api/v1/health) include MySQL and Redis via Actuator.
- [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) and [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs) are enabled by the development profile.
- The Vite development server proxies `/api` to the API on port 8080. Shared deployments should route `/api` through the same origin. `VITE_API_BASE_URL` sets the browser API prefix. Use `VITE_API_PROXY_TARGET` to override the local proxy destination.

Run `.\mvnw.cmd -B -ntp verify` from `backend/` with Docker running. From `frontend/`, run `npm.cmd run lint`, `npm.cmd run typecheck` and `npm.cmd run build`. The integration tests start separate MySQL and Redis containers.

Stop Spring Boot and Vite with Ctrl+C in their respective terminals. From the workspace root run `docker compose down`. Named volumes retain local data. MySQL reads its initial account settings when it initializes a new data directory.


## Known limitations and future enhancements

The administrator UI covers approvals, payments and reviews. Account enablement and disablement require operator intervention. Separate vendor payouts and account-management APIs remain future work.

This academic MVP uses one service bay per vendor, one business timezone, manual refund review and Razorpay Test Mode. The [published Phase 9 workflow](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49131631946) passed on the previous stack. The [Phase 10A report](docs/PHASE10A_REPORT.md) covers the Boot 4 migration, dependency scans and platform checks. See the [private deployment plan](docs/CLOUD_DEPLOYMENT.md) before choosing a host. Native ARM operation, external provider webhook acceptance, an independent accessibility review and public deployment approval remain outstanding.
