# Deployment and recovery

For the live service, see the [Azure deployment guide](AZURE_DEMO.md). This document describes a private rehearsal with a local MySQL container and a separate staging procedure. Do not apply its database or proxy commands to the hosted demo.

See the [self-contained VM guide](CLOUD_DEPLOYMENT.md) for isolated credentials, first administrator setup, private access and restore instructions. The deployment images now install OS security updates at build time. Use a fresh build and rescan before each release.

## Local release rehearsal

Use Docker with Compose v2 and BuildKit on a Linux host or Docker Desktop. Keep the development project (`docker-compose.yml`) separate. The release project (`compose.deploy.yml`) uses different named volumes, networks and ports. The first build needs registry access. The database and cache have no host port. Only Nginx publishes a port, bound to loopback.

1. In a private directory outside the checkout, create a permissions-restricted environment file. Set independent, randomly generated MYSQL_PASSWORD, MYSQL_ROOT_PASSWORD and REDIS_PASSWORD values. Set JWT_SIGNING_SECRET to Base64 of at least 32 random bytes. Set WEB_PORT to 8090 or a free local port. Set RAZORPAY_ENABLED=false unless explicitly exercising Test Mode. For checkout supply RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET and RAZORPAY_WEBHOOK_SECRET. Never put these in Vite variables. Use a clean shell without stale exported values, which take precedence over the file.
2. From the repository root, substitute your file path below. Keep the project name consistent for later restarts.

```powershell
$file = Join-Path $HOME 'private/drivehub-release.env'
docker compose --env-file $file -f compose.deploy.yml config --quiet
docker compose --env-file $file -f compose.deploy.yml up -d --build --wait --wait-timeout 240
docker compose --env-file $file -f compose.deploy.yml ps
Invoke-RestMethod http://127.0.0.1:8090/api/v1/health
```

3. Open [the web application](http://127.0.0.1:8090/). Verify direct route reloads and the catalogs. New storage starts empty. Development bootstrap and API documentation are disabled. To provision the first admin on a new private installation, configure [private mail delivery](CLOUD_DEPLOYMENT.md#email-and-test-checkout), register a dedicated operator and complete email verification. An authorized database operator must verify the account out of band and grant ADMIN to that one user ID in user_roles through a controlled maintenance transaction. Record the change and sign in again. Never enable development bootstrap on a public installation.
4. Stop with `docker compose --env-file $file -f compose.deploy.yml down`. Keep the volumes. A changed environment password does not change an initialized MySQL account. Coordinate password rotation with database changes.

The Java and Node build stages copy only the required project inputs. Runtime images use a non-root Java process and unprivileged Nginx. MySQL and Redis sit on an internal data network. Nginx serves the static bundle and forwards /api/v1 through Docker DNS. The API can reach Razorpay outbound. Compose checks authenticated data-service health before API startup, then API health before Nginx. Logs rotate at 10 MB with three files per service. Environment secrets remain readable by Docker administrators. For hosting, use managed secrets and restrict daemon access. Pin tested image digests before long-lived deployments.

## Restricted webhook acceptance

Use an owner-controlled staging hostname with a valid HTTPS certificate, public DNS and an authorized operator. A staging host running the isolated stack can keep the DriveHub UI private over an authenticated SSH port forward. The public reverse proxy should listen on 443 and expose **only** the webhook. Use a separate staging hostname for this test. The exact path is `/api/v1/webhooks/razorpay`. Replace `hooks.example.org` below with an approved real hostname. The example address cannot receive payments.

```nginx
server {
    listen 443 ssl;
    server_name hooks.example.org;
    ssl_certificate /etc/tls/fullchain.pem;
    ssl_certificate_key /etc/tls/privkey.pem;
    location = /api/v1/webhooks/razorpay {
        limit_except POST { deny all; }
        client_max_body_size 64k;
        proxy_pass http://127.0.0.1:8090;
        proxy_set_header Host $host;
        proxy_set_header X-Razorpay-Signature $http_x_razorpay_signature;
        proxy_set_header X-Razorpay-Event-Id $http_x_razorpay_event_id;
    }
    location / { return 404; }
}
```

- Obtain separate approval for public ingress after the [security review](SECURITY.md). Use an isolated staging database and a dedicated Test Mode merchant configuration or coordinate with anyone sharing the account. Use the same test credentials as the isolated API. Enable automatic capture. Do not use a public tunnel to the full web or backend port.
- To isolate webhook effects, add the following temporary override outside the checkout. Start the stack with both `-f compose.deploy.yml -f /private/webhook-test.yml` in that order. Recreate the backend immediately before testing and finish within the first hour. Otherwise the recovery worker could also apply the capture.

```yaml
services:
  backend:
    environment:
      DRIVEHUB_PAYMENTS_SWEEP_MS: "3600000"
```

- On the approved staging host, deploy the exact-match TLS ingress above with a valid certificate. Keep the authenticated UI on loopback. An operator with SSH access can forward it privately with `ssh -N -L 18090:127.0.0.1:8090 operator@your-staging-host` and browse to `http://127.0.0.1:18090`. Check that GET on the public webhook path is denied and that other paths return 404. Do not forward the database, Redis or management ports.
- Follow [Razorpay setup](https://razorpay.com/docs/webhooks/setup-edit-payments/). In Test Mode open Accounts & Settings → Website and app settings → Webhooks → Add New Webhook. Enter `https://hooks.example.org/api/v1/webhooks/razorpay` with the approved hostname substituted. Enter the existing webhook secret privately. Select payment.captured and payment.failed, configure an alert address and enable delivery. Do not use the key secret for webhook validation.
- Verify other public routes are denied. In browser developer tools block only `*/api/v1/me/bookings/*/payment-verification`. Make a **new** small Test Mode payment. Confirm that the browser callback was blocked. Record the provider delivery attempt, successful ingress POST and HTTP 204, a PROCESSED inbox event and one CONFIRMED booking. Use the read-only check below with a locally bound booking ID. A 204 alone does not prove the financial effect. If available replay the event in the provider dashboard and recheck unchanged counts. For a failed payment confirm that no booking is confirmed solely by that event. See [Razorpay validation](https://razorpay.com/docs/webhooks/validate-test/).
- Razorpay expects a successful 2xx acknowledgement within five seconds. Record the observed status and elapsed time without logging the body. This test specifically expects HTTP 204 from DriveHub.
- Disable the temporary provider webhook first. Remove the public route, close the private SSH session, revoke temporary access, recreate the stack without the temporary override and remove browser request blocking. Do not retain payloads, signatures or provider IDs in public evidence.

```sql
SELECT b.status,
 (SELECT COUNT(*) FROM payments p WHERE p.applied_order_id=o.id) AS applied,
 (SELECT COUNT(*) FROM notifications n WHERE n.booking_id=b.id AND n.booking_status='CONFIRMED') AS notices,
 (SELECT COUNT(*) FROM webhook_inbox w WHERE w.provider_order_id=o.provider_order_id
    AND w.state='PROCESSED') AS processed
FROM bookings b JOIN payment_orders o ON o.booking_id=b.id WHERE b.id=?;
```

## Hosting and recovery

Do not expose this rehearsal as a public service. Before hosting, recheck framework support and security updates, review trusted proxy addressing and quotas, enforce TLS with renewal, configure monitoring and test restore. Keep Swagger, Actuator, admin bootstrap, MySQL and Redis private. Terminate HTTPS at a controlled edge with request size limits and no body logging. Same-origin routing avoids credentialed wildcard CORS.

Before updates, use a restricted backup account and a MySQL 8.4 consistent logical backup (single transaction, triggers, routines and events) or a managed snapshot. Encrypt backups and store outside the checkout and host with access controls and retention. Keep encryption keys separate. Test restoration into a separate empty MySQL instance with outbound payments disabled. Compare migration history, users, bookings, inventory owners, captures and open cases before cutover. Stop writes for final recovery, reconcile any provider activity since the snapshot and rotate affected secrets. Roll back application images only against a compatible schema. Prefer forward migrations. Redis recovery must never reconstruct authoritative bookings.
