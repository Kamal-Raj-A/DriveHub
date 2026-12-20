# DriveHub on a Linux VM

This is a plan for a future approved host. Azure for Students is the preferred candidate. Deployment remains unapproved. Use [compose.deploy.yml](../compose.deploy.yml) on a single private VM. The same configuration works with local persistent disks across providers. Keep the development Compose project separate. See [Phase 10A evidence](PHASE10A_REPORT.md).

See the [Phase 10A.3 Azure decision and portal procedure](AZURE_READINESS.md) for current cost comparisons and the limited-hours plan. Earlier estimates remain below for comparison.

## Provider and capacity checks

[Student Pack](https://education.github.com/pack) benefits have been obtained. The owner reports an activated Azure for Students subscription with USD 100 credit and USD 10 monthly alerts. No resources have been provisioned. Verify the actual subscription, quota, remaining credit, expiry and spending limit before any deployment. Keep the local demo if verification fails or activation requires a paid plan. A budget alert alone cannot enforce a spending cap. Plan an export and shutdown before credits expire.

| Light demo estimate | vCPU | RAM | Persistent SSD |
| --- | ---: | ---: | ---: |
| Trial floor with prebuilt images | 2 | 4 GB | 40 GB |
| Recommended for on-host builds | 2–4 | 8–12 GB | 70–80 GB |

These are planning estimates. Prefer the recommended size for the commands below. Reserve 1–2 GB for Ubuntu, 2–3 GB for Java, 1–2 GB for MySQL and about 1 GB for Nginx and Redis combined. Allow 20–30 GB for builds and cache. Monitor memory and avoid concurrent builds. No prebuilt registry images are currently published.

Prefer Ubuntu Server 24.04 LTS AMD64 for the first trial. The complete stack ran on AMD64. Check the [runtime assessment](SECURITY.md#current-dependency-assessment) before selecting an image. Repeat startup, migrations, role flows and contention tests on real ARM before considering ARM64. No provider SDK, host JVM or Node installation is required.

## Azure for Students estimate · 18 December 2026

The [student offer](https://azure.microsoft.com/en-us/pricing/offers/ms-azr-0170p/) requires age 18+, full-time enrollment at an accredited two- or four-year degree-granting institution and academic email verification. Eligible students can sign up without a credit card for USD 100 over 12 months. Confirm eligibility separately with Microsoft. Assume service stops when credit runs out and exclude any renewal. The [listed free VM hours](https://azure.microsoft.com/en-us/free/students/) cover smaller SKUs. The 1 GiB AMD B2ats v2 is too small for this stack.

Budget one burstable [Standard_B2als_v2](https://learn.microsoft.com/en-us/azure/virtual-machines/sizes/general-purpose/basv2-series) (2 vCPU, 4 GiB) running MySQL, Redis, Spring Boot and Nginx with React. Prebuild images elsewhere, load them privately and check memory, swap, CPU credits and disk use during a representative demo. The JVM's 70% maximum heap setting leaves little headroom without a container limit. Prefer 8 GiB B2as v2 if memory pressure persists. All values below are USD retail estimates before tax.

| Region | Linux per hour | E6 disk per month | 730 h total | Months on $100 | 40 h total | Months on $100 | 8 GiB at 730 h |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Central India | 0.0246 | 5.28 | 27.27 | 3.67 | 10.05 | 9.95 | 45.23 |
| South India | 0.0530 | 4.80 | 47.57 | 2.10 | 10.72 | 9.32 | 86.26 |
| West India | 0.0481 | 5.28 | 44.42 | 2.25 | 10.99 | 9.10 | 79.61 |

Use the [Azure Retail Prices API](https://learn.microsoft.com/en-us/rest/api/cost-management/retail-prices/azure-retail-prices) with Consumption pricing, Linux on-demand meters and region names centralindia, southindia and westindia. Exclude Windows, Spot, Low Priority and Cloud Services. A price does not guarantee student capacity. No matching B2als v2 rate was returned for India South Central. Confirm [region access](https://learn.microsoft.com/en-us/azure/reliability/regions-list) and quota before relying on any region, including Jio locations. Jio India Central and Jio India West returned the same rates as Central India for these meters. Neither is assumed available to a student subscription.

- Multiply hourly compute by allocated hours. For 8 GiB the hourly rates in table order are $0.0492, $0.106 and $0.0963. For demos, run ten four-hour sessions and [deallocate](https://learn.microsoft.com/en-us/azure/virtual-machines/states-billing) the VM between sessions. A guest shutdown alone can leave compute billable. Webhook delivery and scheduled work pause while offline.
- Add one persistent 64 GiB [Standard SSD LRS](https://azure.microsoft.com/en-us/pricing/details/managed-disks/) OS disk including Docker volumes. Budget 1 million operations continuously or 100,000 for demos at $0.0028, $0.00302 and $0.00276 per 10,000. Keep the disk and [Standard static public IPv4](https://azure.microsoft.com/en-us/pricing/details/ip-addresses/) for the full month, including deallocated hours. IPv4 costs $0.005 × 730 = $3.65. No IP has been allocated.
- Add 5 GB of encrypted database dumps in same-region [Hot LRS Blob Storage](https://azure.microsoft.com/en-us/pricing/details/storage/blobs/) at $0.020, $0.0238 and $0.020 per GB-month plus 1,000 writes and 100 reads (under $0.006 total for these requests). This excludes managed backup, snapshots and cross-region replication.
- Allow $0 for [Let's Encrypt](https://letsencrypt.org/getting-started/) certificates with existing DNS and light traffic within the first 100 GB/month of [internet egress](https://azure.microsoft.com/en-us/pricing/details/bandwidth/). Reprice excess traffic, domain registration, paid DNS, telemetry and additional network services separately. Recheck actual costs after the first session. Even the Central India demo schedule exceeds $100 over a full year.

## Fresh Ubuntu host

Use key-only SSH from trusted operator addresses. Deny other inbound traffic in provider and host rules for both IP families. Allow outbound package, registry and time synchronization access. Use a dedicated authorized operator with Docker access, which conveys root-equivalent privileges. On a clean host follow [Docker's Ubuntu repository instructions](https://docs.docker.com/engine/install/ubuntu/) and check for conflicting packages before installation.

```bash
set -euo pipefail
sudo apt-get update
sudo apt-get install -y ca-certificates curl git openssl gnupg
sudo install -d -m 0755 /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
. /etc/os-release
printf 'Types: deb\nURIs: https://download.docker.com/linux/ubuntu\nSuites: %s\nComponents: stable\nArchitectures: %s\nSigned-By: /etc/apt/keyrings/docker.asc\n' \
  "$VERSION_CODENAME" "$(dpkg --print-architecture)" | sudo tee /etc/apt/sources.list.d/docker.sources >/dev/null
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo systemctl enable --now docker
docker info >/dev/null
docker compose version
git clone https://github.com/Kamal-Raj-A/DriveHub.git "$HOME/DriveHub"
cd "$HOME/DriveHub"
git switch --detach bd253ccad5281408c09d133a6a9be8fe61d7a797
docker volume ls --filter label=com.docker.compose.project=drivehub-staging
```

Stop if the project or volumes already exist. Use a persistent host disk and fresh credentials. Never copy the owner's development .env, accounts, database or Docker volumes. The initial MySQL startup creates drivehub and its application user. Flyway applies V1–V9. Verify zero users before registering the operator.

## Private startup

Run from the repository root in a clean Bash session on the approved host. Check that the deployment project name and volumes are unused before the first startup. Generate secrets **once**. The file creation fails if the target already exists.

```bash
set -euo pipefail
umask 077
mkdir -p "$HOME/.config/drivehub"
file="$HOME/.config/drivehub/staging.env"
(
  set -o noclobber
  {
    for key in MYSQL_ROOT_PASSWORD MYSQL_PASSWORD REDIS_PASSWORD JWT_SIGNING_SECRET; do
      printf '%s=%s\n' "$key" "$(openssl rand -base64 48)"
    done
    printf '%s\n' WEB_PORT=8090 RAZORPAY_ENABLED=false
  } > "$file"
)
```

Before first registration configure [mail delivery](#email-and-test-checkout) separately. The file supplies MYSQL_ROOT_PASSWORD, MYSQL_PASSWORD, REDIS_PASSWORD and a Base64 JWT_SIGNING_SECRET. Keep it mode 0600 and back it up separately. WEB_PORT controls loopback only. Compose selects the production profile, disables development admin and Swagger, and supplies internal service addresses. Leave RAZORPAY_ENABLED=false and the three payment values unset for first boot. Never put secrets in VITE_ variables.

For all subsequent commands start in the repo and define the function below. Never print expanded Compose configuration. A clean environment prevents exported development values overriding the private file.

```bash
file="$HOME/.config/drivehub/staging.env"
dc() {
  env -i HOME="$HOME" PATH="$PATH" COMPOSE_PARALLEL_LIMIT=1 \
    docker compose --env-file "$file" -p drivehub-staging -f compose.deploy.yml "$@"
}
uname -m
docker compose version
dc config --quiet
dc build --pull --no-cache
dc up -d --no-build --wait --wait-timeout 420
dc ps
curl -fsS http://127.0.0.1:8090/api/v1/health
curl -sSo /dev/null -w '%{http_code}\n' http://127.0.0.1:8090/actuator/health
curl -sSo /dev/null -w '%{http_code}\n' http://127.0.0.1:8090/swagger-ui/index.html
curl -sSo /dev/null -w '%{http_code}\n' http://127.0.0.1:8090/api/v1/admin/dashboard
```

Expect x86_64 or aarch64, four healthy services, UP, 404, 404 and 401. Require a fresh V9 database. Only Nginx should publish a port, bound to 127.0.0.1. MySQL and Redis share an internal network with the API. The API can make outbound calls. The release profile disables Swagger and development bootstrap. The JVM, web server and cache run unprivileged. MySQL initializes storage before switching to its service user. Containers use no-new-privileges, health checks, restart unless stopped and three rotating 10 MB logs each. Health alone does not restart an unhealthy process. Alert on sustained failures. Stop with `dc down` and retain both volumes. Changing an environment password does not rotate initialized database users.

## First administrator

1. Keep ingress closed. From the operator workstation run `ssh -N -L 18090:127.0.0.1:8090 operator@approved-host`. Visit `http://127.0.0.1:18090` and register a dedicated customer through the UI. Use unique demo identities and passwords. Complete email verification through the approved mail channel and verify the operator and registered address out of band. Do not use vendor registration.
2. Run `dc exec -e MYSQL_HISTFILE=/dev/null mysql mysql -u drivehub -p drivehub` and enter the private application database password at its prompt. Confirm the intended ID and normalized email privately. A single authorized operator should perform this maintenance. Replace both placeholders before running the grant.

```sql
SELECT id, email_normalized FROM users WHERE status='ACTIVE';
SELECT GET_LOCK('drivehub.first-admin', 5);
-- Continue only if the lock result was 1.
START TRANSACTION;
SET @operator_id = NULL, @operator_email = 'replace-with-verified-address';
INSERT INTO user_roles(user_id, role)
SELECT u.id, 'ADMIN' FROM users u
JOIN user_roles r ON r.user_id=u.id AND r.role='CUSTOMER'
LEFT JOIN user_roles existing ON existing.role='ADMIN'
WHERE u.id=@operator_id AND u.email_normalized=@operator_email
  AND u.status='ACTIVE' AND u.verification='VERIFIED' AND existing.user_id IS NULL
  AND IS_USED_LOCK('drivehub.first-admin')=CONNECTION_ID();
SELECT ROW_COUNT();
SELECT user_id FROM user_roles WHERE role='ADMIN';
```

3. Commit only on exactly one inserted row and exactly one matching administrator. Otherwise run `ROLLBACK;` and investigate. After `COMMIT;` or rollback run `SELECT RELEASE_LOCK('drivehub.first-admin');` and disconnect. Record operator, time and outcome privately. Sign in again to verify the role. Do not repeat for additional admins. Create separate demo customer and vendor accounts through normal registration and approval.

## HTTPS proposal, disabled in this phase

After security clearance and separate authorization, place a maintained host proxy such as [Caddy](https://caddyserver.com/docs/automatic-https) in front of the loopback listener. Use a controlled domain, accurate DNS, renewable trusted TLS and only approved HTTP challenge/redirect and HTTPS ports. A private demo can instead keep the SSH forward and avoid public DNS. Sample site block for later review only.

```caddyfile
demo.example.org {
    @blocked path /actuator* /swagger* /v3/api-docs* /api/v1/webhooks/*
    respond @blocked 404
    reverse_proxy 127.0.0.1:8090
}
```

For an approved public site, point DNS A and only working AAAA records at the host. Substitute the real hostname, validate the Caddyfile, allow only the required 80/443 traffic, check HTTP redirection and verify the certificate and renewal. Keep 8090 private. Do not enable this example during preparation.

For separately approved Test Mode delivery, keep the site block above and use the dedicated HTTPS hostname in the [restricted webhook procedure](DEPLOYMENT.md). Set RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET and RAZORPAY_WEBHOOK_SECRET privately in the VM file, set RAZORPAY_ENABLED=true and recreate the API with dc up -d --no-build --wait backend. Follow the linked instructions for the POST-only route, payment.captured and payment.failed events, callback isolation, proof of one applied capture and teardown. Return to disabled mode afterwards.

Keep webhooks disabled until separate [provider acceptance](DEPLOYMENT.md). Require edge limits per real client, a body size policy, request timeouts and log redaction. Do not trust client-supplied forwarding headers. Current anonymous application limits group proxied requests by peer. Keep the React app and /api/v1 on the same origin. Do not permit credentialed wildcard CORS. Never expose management, database or cache ports. Before opening any route, verify external denials, renewal, backup recovery and native ARM smoke tests if selecting ARM. Use only a fresh Test Mode merchant configuration if later approved.

## Routine operations

In each new Bash session run `cd "$HOME/DriveHub"`, set `set -euo pipefail` and define the same `file` and `dc` as above. Run individual commands as needed.

| Operation | Command |
| --- | --- |
| Start or reconcile | `dc up -d --no-build --wait --wait-timeout 420` |
| Stop while retaining data | `dc stop` |
| Recent service logs | `dc logs --tail 100 backend web` |
| Follow logs privately | `dc logs -f --tail 50` |
| Health | `dc ps` and `curl -fsS http://127.0.0.1:8090/api/v1/health` |
| Capacity | `docker stats --no-stream`, `df -h`, `free -h` |

Check after each change and reboot. Alert on repeated restarts, failed health, low memory, >80% disk use, overdue backups and expiring certificates. Keep logs private. Never use volume removal for a routine update.

## Approved updates and application rollback

Use a dedicated detached checkout. Pause traffic and jobs and complete the encrypted backup below first. Verify a clean checkout, CI success and database compatibility. Retain the current images because package updates can make rebuilding an old commit differ. Record the previous SHA, private environment file version and image IDs outside the checkout.

```bash
test -z "$(git status --porcelain)"
previous=$(git rev-parse HEAD)
echo "$previous"
git fetch origin main
read -rp 'Approved full commit SHA: ' next
[[ "$next" =~ ^[0-9a-f]{40}$ ]]
git merge-base --is-ancestor "$previous" "$next"
git merge-base --is-ancestor "$next" origin/main
for service in backend web mysql redis; do
  docker image tag "drivehub-staging-$service:latest" "drivehub-rollback-$service:$previous"
done
git switch --detach "$next"
dc config --quiet
dc build --pull --no-cache
dc up -d --no-build --wait --wait-timeout 420
dc ps
curl -fsS http://127.0.0.1:8090/api/v1/health
```

Check migrations, anonymous denials, operator login and catalog access before reopening. If a release fails, keep traffic closed. Only use the following rollback if both the schema and storage formats remain compatible. Restore the matching private configuration if it changed. In a new session set `previous` to the recorded SHA first.

```bash
git switch --detach "${previous:?set previous SHA}"
for service in backend web mysql redis; do
  docker image tag "drivehub-rollback-$service:$previous" "drivehub-staging-$service:latest"
done
dc up -d --no-build --force-recreate --wait --wait-timeout 420
dc ps
curl -fsS http://127.0.0.1:8090/api/v1/health
```

For incompatible migrations, preserve the failed installation and restore into an independent environment or roll forward. Never point an older database engine at an incompatible data directory.

## GitHub release control

The [workflow](../.github/workflows/ci.yml) runs tests and frontend checks on pushes and pull requests. It does not deploy. Use the approved full SHA from a successful main run for the manual procedure. If separately authorized later, use a manual workflow with a protected [GitHub environment](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments), main-only deployments, an independent reviewer where available and one deployment at a time. Verify the exact SHA and checks again, use short-lived access to an authorized private runner or operator, back up, deploy, probe and record the result. Keep runtime secrets on the VM. Never run untrusted PR jobs on a deployment runner.

## Backup and recovery

Use a verified GPG recipient with the private key off-host. Run from the deployment checkout with the dc function. Keep payments disabled and stop writes before backup. This uses the configured application user inside MySQL for the current schema, which has no stored routines or scheduled database events. Review privileges and dump options if that changes.

```bash
set -euo pipefail
umask 077
mkdir -p "$HOME/drivehub-backups"
out="$HOME/drivehub-backups/drivehub-$(date -u +%Y%m%dT%H%M%SZ).sql.gpg"
: "${BACKUP_RECIPIENT:?set verified GPG recipient fingerprint}"
dc stop web backend
dc exec -T mysql sh -ec 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysqldump -u drivehub --single-transaction --no-tablespaces --set-gtid-purged=OFF --triggers drivehub' |
  gpg --encrypt --recipient "$BACKUP_RECIPIENT" --output "$out"
(cd "$HOME/drivehub-backups" && sha256sum "$(basename "$out")" > "$(basename "$out").sha256")
```

Copy both files to approved encrypted off-host storage. Record commit and image IDs. Keep dated copies within retention and cost limits. For backup only, restart with `dc up -d --no-build --wait --wait-timeout 420`. For an update leave writes paused.

On a **separate isolated recovery host**, repeat the private setup through the build step with fresh credentials, keeping the API offline. Use only an empty recovery volume. Set `out` to the copied encrypted file and supply decryption through an authorized operator. Do not place long-lived private keys on the application host.

```bash
set -euo pipefail
dc up -d --no-build --wait --wait-timeout 420 mysql
(cd "$(dirname "$out")" && sha256sum -c "$(basename "$out").sha256")
test "$(dc exec -T mysql sh -ec 'MYSQL_PWD="$MYSQL_PASSWORD" mysql -u drivehub -Nse "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()" drivehub')" = 0
gpg --decrypt "$out" | dc exec -T mysql sh -ec 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -u drivehub drivehub'
dc exec -T mysql sh -ec 'MYSQL_PWD="$MYSQL_PASSWORD" mysql -u drivehub drivehub -e "SELECT version,success FROM flyway_schema_history ORDER BY installed_rank; SELECT COUNT(*) FROM bookings;"'
```

Verify V1–V9, user and payment counts, inventory ownership, claims and open cases before starting the matching API. Rebuild Redis from empty storage. Reconcile any later provider activity before cutover. A single VM has no automatic failover. Rehearse recovery before public use.

## Email and test checkout

Mailpit is for closed development. Never publish it. A hosted account flow needs an approved mail channel before signup. The four-container deployment has no SMTP server. Its loopback defaults cannot deliver mail. The [single-inbox pilot](PHASE10A2_TEST_REPORT.md#restricted-gmail-delivery) preceded the locally approved multi-user review. Cloud approval is separate.

For a future approved host set FRONTEND_URL to the exact HTTPS browser origin without a trailing slash. Choose MAIL_MODE=SMTP and supply the [authenticated submission settings](AUTHENTICATION_RECOVERY.md#private-gmail-setup) and SUPPORT_EMAIL privately to Compose. Validate with one permitted inbox before considering general delivery. Use a verified sender. OTP_MINUTES and RESET_MINUTES default to 10 and 15. Validate delivery, expiry, retries and abuse controls before opening registration. Only public contact values belong in the Vite build environment (VITE_DEVELOPER, VITE_SUPPORT_EMAIL, VITE_SUPPORT_PHONE, VITE_LINKEDIN, VITE_GITHUB).

First check whether the institution offers approved application SMTP submission within quota at no cost. Otherwise assess [Azure Communication Services SMTP](https://learn.microsoft.com/en-us/azure/communication-services/quickstarts/email/send-email-smtp/smtp-authentication), including domain and sender setup, least-privilege Entra credentials, TLS, quotas and current charges. Verify student subscription eligibility and costs before enabling anything. Student Pack membership alone guarantees no delivery allowance.

Keep a separate set of Test Mode secrets on the host. Validate GET /api/v1/checkout through Nginx. For a later authorized test configure payment.captured and payment.failed at `https://<demo-domain>/api/v1/webhooks/razorpay`. Preserve raw bytes, signature and event ID. Verify dashboard delivery, a replay with one financial effect and late-payment reconciliation before opening access. See [provider rehearsal](DEPLOYMENT.md).

### Enabling transactional email for all roles

1. Use a dedicated deployment sender and a fresh database. Keep the local Gmail override out of Azure. Confirm provider eligibility, cost, quota, sender verification and domain authentication before enabling mail. Use [authenticated SMTP submission on port 587](https://learn.microsoft.com/en-us/troubleshoot/azure/virtual-network/troubleshoot-outbound-smtp-connectivity) with mandatory STARTTLS. No inbound SMTP port is required.
2. Keep SMTP secrets in a restricted backend configuration or inject them at deployment from [Azure Key Vault](https://learn.microsoft.com/en-us/azure/key-vault/general/basic-concepts). Use the approved HTTPS browser origin for `FRONTEND_URL`. Keep registration and recovery rate limits, configure trusted per-client limits at ingress and monitor aggregate failures and quota use. Keep mail debugging off.
3. Start with one controlled `MAIL_ALLOWED_RECIPIENT`. With ingress private, verify OTP, recovery, vendor decisions, quotes, bookings and Test Mode confirmations. Change the permitted test inbox between roles as needed. Check actual receipt separately from SMTP acceptance. Never use imported demo, legacy or unverified addresses as a distribution list.
4. **Only after approval**, explicitly set `MAIL_ALLOWED_RECIPIENT=` in the Azure backend environment. The application treats a missing or blank value as unrestricted. Check for unintended overrides, run `dc config --quiet`, then `dc up -d --no-deps --force-recreate --wait backend` using the deployment helper defined above. Confirm health and test with controlled accounts before opening ingress. Keep the local review configuration independent.
5. Each event still resolves its intended recipient. No bulk mailing or role change occurs. Registration must reach pending addresses so they can verify. Keep administrator provisioning private. On unexpected delivery or abuse, restrict ingress, restore the approved single recipient and recreate the backend. Review bounce and failure rates. SMTP delivery remains best effort with no durable retry queue.
