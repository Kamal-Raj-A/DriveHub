# Private cloud rehearsal plan

Phase 10A is local only. [Read the evidence and remaining blockers](PHASE10A_REPORT.md) before deciding whether to provision anything. These instructions describe a future, separately approved rehearsal. Keep the public edge disabled.

## Budget and prerequisites

[Oracle Always Free](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm) lists 1,500 OCPU-hours and 9,000 GB-hours monthly for VM.Standard.A1.Flex in the home region. A single 2 OCPU, 12 GB VM for 744 hours would use 1,488 and 8,928 respectively. The allowance is shared. Check current free usage, local capacity, console eligibility and the total estimated bill before creation. Wait if capacity is unavailable. Avoid paid fallback, account upgrades, paid images, gateways, load balancers and reserved addresses. Idle VMs may be reclaimed. Check address, network transfer, domain and backup charges separately. Zero cost cannot be guaranteed.

Plan for an ARM64 Ubuntu LTS image on a 70–80 GB boot disk within the shared 200 GB block allowance. Allow about 15 GB for OS and logs, 20–30 GB for images and build cache, 10 GB for demo data and 15 GB of headroom. Estimate 1–2 GB for the host, 2–3 GB for the JVM, 1–2 GB for MySQL and up to 1 GB for Redis and Nginx together. Reserve spare RAM for builds and file cache. Use both CPUs for serial builds, monitor disk, container RSS and restart counts. These are planning estimates for light traffic. Use prebuilt scanned images if building competes with running services.

Use an approved private access path, key-only SSH, a restricted operator account and current [Docker Engine with the Compose plugin](https://docs.docker.com/engine/install/ubuntu/). Treat Docker access as root. Permit SSH only from trusted operator addresses. Deny all other inbound traffic at both OCI network rules and the host. Check IPv6 separately. Use a clean checkout of the approved cloud commit. Never copy the development .env, database, accounts, volumes or API keys.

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

Expect aarch64, four healthy services, UP, 404, 404 and 401. Require a fresh V6 database. Only Nginx should publish a port, bound to 127.0.0.1. MySQL and Redis share an internal network with the API. The API can make outbound calls. The release profile disables Swagger and development bootstrap. The JVM, web server and cache run unprivileged. MySQL initializes storage before switching to its service user. Containers use no-new-privileges, health checks, restart unless stopped and three rotating 10 MB logs each. Health alone does not restart an unhealthy process. Alert on sustained failures. Stop with `dc down` and retain both volumes. Changing an environment password does not rotate initialized database users.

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

Keep webhooks disabled until separate [provider acceptance](DEPLOYMENT.md). Require edge limits per real client, a body size policy, request timeouts and log redaction. Do not trust client-supplied forwarding headers. Current anonymous application limits group proxied requests by peer. Keep the React app and /api/v1 on the same origin. Do not permit credentialed wildcard CORS. Never expose management, database or cache ports. Before opening any route, verify external denials, renewal, backup recovery and the native ARM smoke tests. Use only a fresh Test Mode merchant configuration if later approved.

## Backup and recovery

Use a dedicated restricted backup account, a protected MySQL client option file and an encrypted destination outside the VM. For a small installation pause writes, capture an InnoDB consistent logical backup and store its checksum with the commit, image digests and migration version. Keep encryption keys separate. Example on an authorized backup host with a private MySQL connection, Bash pipefail and a verified recipient.

```bash
set -euo pipefail
umask 077
out="drivehub-$(date -u +%Y%m%dT%H%M%SZ).sql.gpg"
mysqldump --defaults-extra-file="$HOME/.config/drivehub/backup.cnf" \
  --single-transaction --no-tablespaces --set-gtid-purged=OFF --triggers --routines --events drivehub |
  gpg --encrypt --recipient "$BACKUP_RECIPIENT" --output "$out"
sha256sum "$out" > "$out.sha256"
```

Keep multiple dated encrypted copies off-host under a retention and cost limit. Before cutover test `sha256sum -c "$out.sha256"` and pipe `gpg --decrypt "$out"` to a MySQL client configured for a **separate empty** restore database. Disable payments and jobs during import. Verify V1–V6 checksums, inventory ownership, claims, bookings, captures and open cases, then run health and role checks. Reconcile outstanding provider activity before restoring writes. Rebuild Redis cache from MySQL. Use prior images only with compatible schemas. A single VM has no failover.
