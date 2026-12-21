# Developer installation

Use [Docker Quick Start](../README.md#docker-quick-start) for a populated system. This alternative runs source code with a fresh, empty database. Use a separate checkout. Avoid running multiple projects on the same ports.

Install JDK 21 and set JAVA_HOME. Use Node 22.12+ in the 22.x line (CI uses 22.18), npm 10 or 11 (verified with 11.5.0), Docker with Linux containers and Compose v2. Maven downloads through the wrapper. Docker provides MySQL 8.4, Redis 7.4 and Mailpit. Build and test on a machine with at least 8 GB available to Docker when possible.

## Configure once

In the repository root copy the example only if no local settings exist.

```powershell
# PowerShell 7.3+
if (!(Test-Path .env)) { Copy-Item .env.example .env }
```

```sh
# Linux or macOS
test -e .env || cp .env.example .env
chmod 600 .env
```

Use this Node command from the root in either shell to populate only empty secrets. Keep your own .env out of Git. Changing MySQL passwords in this file after initialization does not reset the database account.

```sh
node -e 'const fs=require("node:fs"),crypto=require("node:crypto"); const p=".env"; fs.writeFileSync(p,fs.readFileSync(p,"utf8").replace(/^(MYSQL_PASSWORD|MYSQL_ROOT_PASSWORD|REDIS_PASSWORD|JWT_SIGNING_SECRET)=(?=\r?$)/gm,(_,k)=>k+"="+crypto.randomBytes(48).toString("base64")))'
docker compose up -d --wait
```

Use PowerShell 7.3+ with standard native argument passing for the Node command. The command generates a separate random value for each blank password and signing key.

## Run in two terminals

Start each terminal in the repository root. Spring runs Flyway on startup. Vite proxies /api to the backend.

```powershell
# PowerShell 7, terminal 1
Set-Location backend
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=dev'
# Terminal 2
Set-Location frontend
npm.cmd ci
npm.cmd run dev
```

```sh
# Linux or macOS, terminal 1
(cd backend && sh mvnw spring-boot:run -Dspring-boot.run.profiles=dev)
# Terminal 2
(cd frontend && npm ci && npm run dev)
```

Open [web](http://127.0.0.1:5173), [API health](http://127.0.0.1:8080/api/v1/health), [Swagger](http://127.0.0.1:8080/swagger-ui/index.html), [OpenAPI](http://127.0.0.1:8080/v3/api-docs) or [Mailpit](http://127.0.0.1:8025). Stop both terminals with Ctrl+C and run `docker compose stop` in the root. Keep volumes for subsequent sessions.

## Settings reference

The [demo](../compose.demo.yml) generates private settings and uses fixed internal addresses. It needs no env file. Use [.env.example](../.env.example) for source development. Follow [deployment settings](CLOUD_DEPLOYMENT.md) separately for a private host.

| Variables | Purpose | Required / scope | Example or default |
|---|---|---|---|
| MYSQL_DATABASE, MYSQL_USER | Schema and app login | Development defaults | drivehub |
| MYSQL_PASSWORD, MYSQL_ROOT_PASSWORD | Independent database passwords | Required for development and host | Generate separately |
| MYSQL_PORT, REDIS_PORT | Local database ports | Optional development | 3306, 6379 |
| JDBC_URL, REDIS_HOST | Container endpoints | Host Compose supplies | Internal network |
| REDIS_PASSWORD | Cache authentication | Required | Generate privately |
| JWT_SIGNING_SECRET, JWT_TTL_SECONDS | Signing key and lifetime | Required key, optional lifetime | Random Base64, 900 |
| DEV_ADMIN_ENABLED, DEV_ADMIN_EMAIL, DEV_ADMIN_PASSWORD | Initial operator | Optional dev profile only | false, empty |
| MAIL_MODE, MAIL_HOST, MAIL_PORT | Delivery transport | Local defaults | MAILPIT, 127.0.0.1, 1025 |
| MAIL_USERNAME, MAIL_PASSWORD, MAIL_FROM | Authenticated sender | SMTP only | Private app password and approved address |
| MAIL_SMTP_AUTH, MAIL_STARTTLS_ENABLE, MAIL_STARTTLS_REQUIRED | Secure submission | Mandatory true for SMTP | true |
| MAIL_FROM_NAME, SUPPORT_EMAIL | Sender and support | Optional | DriveHub, support@example.invalid |
| MAIL_ALLOWED_RECIPIENT | Restrict SMTP testing | Optional, blank allows all eligible addresses | One controlled inbox |
| FRONTEND_URL, OTP_MINUTES, RESET_MINUTES | Recovery origin and validity | Local defaults, set HTTPS origin on host | http://127.0.0.1:5173, 10, 15 |
| RAZORPAY_ENABLED | Enable provider | Optional | false |
| RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET, RAZORPAY_WEBHOOK_SECRET | Test credentials | Required only with provider | Private Test Mode values |
| VITE_API_BASE_URL, VITE_API_PROXY_TARGET | Public prefix and Vite proxy | Optional development | /api/v1, http://127.0.0.1:8080 |
| WEB_PORT | Local deployment proxy | Optional deployment | 8090 |

Never place secrets in VITE variables. Test real SMTP only with authorized recipients. The downloadable demo always uses Mailpit.

## Try the catalog locally

1. Create a vendor account and approve its vendor application using the administrator setup below.
2. Sign in as the vendor and open [My Fleet](http://127.0.0.1:5173/vendor/fleet). Create a car with the form, or send the [optional development vehicle](demo/phase4-car.json) to the vendor create route in Swagger. Use a unique registration on repeat runs. Empty image lists use DriveHub's built-in placeholder.
3. Sign in as the administrator and approve the pending car in [Car listings](http://127.0.0.1:5173/admin/cars). Open [Explore Cars](http://127.0.0.1:5173/cars) in a guest tab and check its availability.
4. In My Fleet, block dates for that car. The return date is exclusive. Repeat the preview after unblocking to see the change.

Use local development accounts and a disposable database for the demo.

## Try a service appointment

1. With the local stack running, sign in as an approved vendor. Open **My Services → Add service**, enter a location, duration and price in rupees, then save. Publish a time tomorrow in IST. Use another service to try an overlapping time and check the conflict.
2. Sign in as a customer. Open **Explore Services**, filter by vendor city or category, choose **View appointments**, select a time and reserve. Check the exact slot terms before payment. Use **Pay Now** in Test Mode or cancel the hold and verify that the time returns.
3. Use **Vendor bookings → Services** to inspect payment status. Confirmed appointments complete after their end through the worker or the vendor completion button. Admins can check **Service catalog**, **Platform bookings** and **Payments and reviews**.

See the [service test report](SERVICE_BOOKING_TEST_REPORT.md) for concurrency evidence and scope.

## Try a rental reservation

1. Publish a car using the catalog steps above. Sign in with a customer account. On **Explore Cars**, open the listing, choose future pickup and return dates and select **Check dates**. Pickup is midnight in Kolkata and must allow the full 15-minute payment window.
2. Select **Reserve car** to hold the quoted dates. The details screen shows the agreed rate, total and countdown. Open **My Bookings** to return to it.
3. In a second customer session, check the same dates. For a conflict demonstration, preview in both sessions before the first customer reserves. The second submission returns an availability conflict.
4. Cancel the unpaid booking or let its deadline pass, then recheck availability. Use **Fleet bookings** as the vendor or **Platform bookings** as the admin to inspect its history.

The [booking test report](BOOKING_TEST_REPORT.md) includes the reproducible contention test and database assertions.

## Make a Razorpay Test Mode payment

1. Keep the existing root `.env`. The backend reads `RAZORPAY_ENABLED=true`, `RAZORPAY_KEY_ID` (prefix `rzp_test_`), `RAZORPAY_KEY_SECRET` and `RAZORPAY_WEBHOOK_SECRET` at startup. The latter two values stay on the server. Restart the backend after configuration changes. From the root, `git check-ignore -v .env` should name the ignore rule and `git ls-files -- .env` should produce no entries.
2. Start MySQL, Redis, Mailpit, the Java API and Vite following [the manual startup steps](#run-in-two-terminals). In the Razorpay Test Mode dashboard, use automatic payment capture for this demonstration. Publish a car through the vendor and admin flows above.
3. Sign in as a customer, reserve a future rental and open **My Bookings → reservation → Pay Now** before the countdown expires. Verify the amount and Test Mode indicator in Razorpay Checkout.
4. In hosted Checkout select **Netbanking**, choose a listed bank and select **Success** on Razorpay's mock bank page. Return to DriveHub. The backend verifies the signed callback and fetches the payment from Razorpay. **CONFIRMED** appears only when the captured amount, order, currency, inventory and deadline match. If capture is still pending, keep the booking open or return from My Bookings. [Razorpay Standard Checkout and test payment methods](https://razorpay.com/docs/payments/payment-gateway/web-integration/standard/integration-steps/)
5. Open **Payment history** to see the capture applied to the reservation. To exercise refund review, cancel a confirmed future booking before pickup and open **Payments and reviews** as an admin. Use **Simulated refunds** to approve or reject with a reason. Record completion separately. No funds move.

### Configure external delivery for an isolated HTTPS staging host

1. After separate approval, use [the restricted staging route](DEPLOYMENT.md) for the webhook POST only. Keep the application private. Configure the same Test Mode merchant credentials and dedicated webhook secret there. Local checkout can verify payment via outbound provider calls while incoming delivery is pending.
2. In the Razorpay dashboard select **Test Mode → Accounts & Settings → Website and app settings → Webhooks → Add New Webhook**. Enter `https://<your-staging-host>/api/v1/webhooks/razorpay`. Enter the same value configured as `RAZORPAY_WEBHOOK_SECRET` in the secret field.
3. Select **payment.captured** and **payment.failed**, set the alert email, save and enable the webhook. Preserve the raw request bytes and both signature and event-ID headers at the HTTPS ingress. [Razorpay webhook setup](https://razorpay.com/docs/webhooks/setup-edit-payments/)
4. Make a new Test Mode payment against that staging instance. With browser verification blocked and provider polling deferred, verify HTTP 204 at ingress and a matching provider delivery. Compare the booking, applied payment and confirmation notice in DriveHub. Re-deliver an event if offered and verify that the counts stay at one. [Razorpay webhook validation](https://razorpay.com/docs/webhooks/validate-test/)

## Sign in and test the three roles

Mailpit is the default local inbox. For a private test with a real address follow [Gmail SMTP setup](AUTHENTICATION_RECOVERY.md#private-gmail-setup). Both modes use HTML and plain text. SMTP requires authenticated STARTTLS and never falls back to the local catcher.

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
