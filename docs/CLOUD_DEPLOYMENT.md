# DriveHub on a Linux VM

This is a plan for a future approved host. No cloud provider has been selected. Use [compose.deploy.yml](../compose.deploy.yml) on a single private VM. The same configuration works with local persistent disks across providers. Keep the development Compose project separate. See [Phase 10A evidence](PHASE10A_REPORT.md).

## Provider and capacity checks

When [Student Pack](https://education.github.com/pack) benefits activate, check the actual offer terms before redeeming. Verify region, Linux VM eligibility, identity checks, card requirements, credit expiry, storage, public IP, outbound traffic, backups, DNS, tax and overages. Reject any offer requiring an unavailable card, paid activation or uncapped charges. A budget alert alone cannot enforce a spending cap. Plan an export and shutdown before credits expire. If no offer qualifies, retain the local demo.

| Light demo estimate | vCPU | RAM | Persistent SSD |
| --- | ---: | ---: | ---: |
| Trial floor with prebuilt images | 2 | 4 GB | 40 GB |
| Recommended for on-host builds | 2–4 | 8–12 GB | 70–80 GB |

These are planning estimates. Prefer the recommended size for the commands below. Reserve 1–2 GB for Ubuntu, 2–3 GB for Java, 1–2 GB for MySQL and about 1 GB for Nginx and Redis combined. Allow 20–30 GB for builds and cache. Monitor memory and avoid concurrent builds. No prebuilt registry images are currently published.

Prefer Ubuntu Server 24.04 LTS AMD64 for the first trial. The complete stack ran on AMD64. ARM64 builds and component checks passed under emulation, including MySQL with native AIO disabled automatically. Repeat startup, migrations, role flows and contention tests on real ARM before exposure. No provider SDK, host JVM or Node installation is required.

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

Stop if the project or volumes already exist. Use a persistent host disk and fresh credentials. Never copy the owner's development .env, accounts, database or Docker volumes. The initial MySQL startup creates drivehub and its application user. Flyway applies V1–V6. Verify zero users before registering the operator.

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

The file supplies MYSQL_ROOT_PASSWORD, MYSQL_PASSWORD, REDIS_PASSWORD and a Base64 JWT_SIGNING_SECRET. Keep it mode 0600 and back it up separately. WEB_PORT controls loopback only. Compose selects the production profile, disables development admin and Swagger, and supplies internal service addresses. Leave RAZORPAY_ENABLED=false and the three payment values unset for first boot. Never put secrets in VITE_ variables.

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
dc build --pull
dc up -d --no-build --wait --wait-timeout 420
dc ps
curl -fsS http://127.0.0.1:8090/api/v1/health
curl -sSo /dev/null -w '%{http_code}\n' http://127.0.0.1:8090/actuator/health
curl -sSo /dev/null -w '%{http_code}\n' http://127.0.0.1:8090/swagger-ui/index.html
curl -sSo /dev/null -w '%{http_code}\n' http://127.0.0.1:8090/api/v1/admin/dashboard
```

Expect x86_64 or aarch64, four healthy services, UP, 404, 404 and 401. Require a fresh V6 database. Only Nginx should publish a port, bound to 127.0.0.1. MySQL and Redis share an internal network with the API. The API can make outbound calls. The release profile disables Swagger and development bootstrap. The JVM, web server and cache run unprivileged. MySQL initializes storage before switching to its service user. Containers use no-new-privileges, health checks, restart unless stopped and three rotating 10 MB logs each. Health alone does not restart an unhealthy process. Alert on sustained failures. Stop with `dc down` and retain both volumes. Changing an environment password does not rotate initialized database users.

## First administrator

1. Keep ingress closed. From the operator workstation run `ssh -N -L 18090:127.0.0.1:8090 operator@approved-host`. Visit `http://127.0.0.1:18090` and register a dedicated customer through the UI. Use unique demo identities and passwords. Verify the operator and registered address out of band. Do not use vendor registration.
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
  AND u.status='ACTIVE' AND existing.user_id IS NULL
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

Keep webhooks disabled until separate [provider acceptance](DEPLOYMENT.md). Require edge limits per real client, a body size policy, request timeouts and log redaction. Do not trust client-supplied forwarding headers. Current anonymous application limits group proxied requests by peer. Keep the React app and /api/v1 on the same origin. Do not permit credentialed wildcard CORS. Never expose management, database or cache ports. Before opening any route, verify external denials, renewal, backup recovery and the native ARM smoke tests. Use only a fresh Test Mode merchant configuration if later approved.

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
dc build --pull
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

Verify V1–V6, user and payment counts, inventory ownership, claims and open cases before starting the matching API. Rebuild Redis from empty storage. Reconcile any later provider activity before cutover. A single VM has no automatic failover. Rehearse recovery before public use.
