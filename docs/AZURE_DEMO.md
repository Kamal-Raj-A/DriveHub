# DriveHub on Azure

[Open the application](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com) · [Explore cars](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com/cars) · [Public health](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com/api/v1/health) · [Verification report](PHASE10B_DEPLOYMENT_REPORT.md)

The public academic demo runs on Azure for Students. The [deployment diagram](../README.md#azure-deployment) shows the paths for browser traffic, server-to-server calls and incoming payment events.

## Choose an environment

| Environment | Data and accounts | Email and payments |
|---|---|---|
| [Hosted customer demo](../README.md#hosted-demo) | Register with an address you control. Shared test inventory changes as visitors reserve dates. | Gmail delivers real messages. Razorpay simulates payments. |
| [Docker Quick Start](../README.md#docker-quick-start) | Local MySQL with disposable examples, including vendor and administrator access | Mailpit on port 18025. Checkout disabled. |
| [Manual development](LOCAL_DEVELOPMENT.md) | Developer database, Spring Boot dev profile and Vite | Mailpit on port 8025 by default. Optional private Test Mode setup. |
| [Release rehearsal](DEPLOYMENT.md) | Four containers on a private host with MySQL on a local volume | Explicit operator settings. Use separate keys, data and network boundaries. |

Use synthetic booking details and a unique password for the public demo. Do not submit sensitive records or real payment information. The generated local password and sample identities belong only to the Docker project.

## Request path and network boundaries

The application subnet contains an Ubuntu Server 24.04 LTS VM, size `Standard_B2ats_v2` with two vCPUs and 1 GiB of RAM. Azure Network Security Groups restrict access, including SSH. Docker Engine and Compose run the frontend, backend and Redis containers. Caddy handles the public HTTPS endpoint and automatic Let's Encrypt certificates.

1. Caddy forwards requests to the private NGINX listener. NGINX serves the React build and supports direct navigation to routes such as `/cars`.
2. NGINX forwards `/api/v1/` to the Spring Boot modular monolith. Browser requests stay on one origin. The API resolves the current user, privileges and resource ownership before protected operations.
3. The API reaches Azure Database for MySQL Flexible Server 8.4 in a separate subnet through VNet integration. Private DNS resolves the database hostname. MySQL connections use TLS.
4. Authenticated Redis 7.4 runs on an isolated Docker network. It holds cache entries and quota counters. The [inventory constraints](DATABASE_DESIGN.md) and durable payment state remain in MySQL.

The [reference Compose file](../compose.deploy.yml) starts its own MySQL server. Its internal database hostname, volume, credentials and backup commands apply to that self-contained topology. Azure uses managed MySQL and separate database users. The public repository contains no live host configuration.

### Reverse proxy contract

The following illustrates the routing boundary, using placeholders for the public hostname and private web upstream. It is not a copy of the deployed Caddyfile.

```caddyfile
<public-hostname> {
    reverse_proxy <private-web-upstream>
}
```

Keep certificate state persistent across restarts. Monitor renewal, redirects, certificate validity and public health separately. Keep management endpoints, Redis and database listeners private. Preserve the request body and signature headers on the webhook path. The [private rehearsal example](CLOUD_DEPLOYMENT.md#private-rehearsal-https-example) deliberately blocks webhooks on the UI host and must not be copied onto this route.

Public health uses `GET /api/v1/health`. The deployed boundary should return 404 for GET requests to `/actuator/health`, `/swagger-ui/index.html`, `/v3/api-docs` and `/api/v1/webhooks/razorpay`. The last restriction applies to GET. Razorpay sends signed events by POST.

## Database changes and delivery

- **Schema.** Flyway owns versioned [migrations](../backend/src/main/resources/db/migration). Use the migration identity for schema changes and the application identity for normal access. Hibernate validates the schema. Add a new migration for changes and check compatibility with the rollback image before applying it.
- **Email.** Gmail SMTP requires authenticated STARTTLS. Registration sends a six-digit verification code. Recovery sends a single-use link. Mail submission happens after commit, so SMTP failure cannot roll back a booking. See [account recovery](AUTHENTICATION_RECOVERY.md) and [delivery limits](SECURITY.md#outbound-mail-limits).
- **Payments.** The server creates Test Mode orders from the stored price. The signed checkout response can trigger an authenticated provider lookup. A separate inbound `POST /api/v1/webhooks/razorpay` is configured for provider events. The API verifies HMAC-SHA256 over the original bytes, records the event ID and digest, and guards the applied financial effect separately. Matching order, amount, currency, captured status and an eligible hold are required for confirmation. Late or conflicting evidence goes to reconciliation. See the [webhook processing rules](ARCHITECTURE.md#webhook-receipt-and-processing) and [HTTP contract](API_CONTRACT.md).

## Operating limits and recovery

This is a single application VM. ZRAM provides compressed swap using physical memory and CPU. Docker restart policies help processes recover after interruption. Neither mechanism provides failover. The reference deployment uses `unless-stopped`. Check the effective policy and restart count for each hosted container after a reboot.

Managed MySQL backups are separate from VM storage. Check the server's backup retention, redundancy and earliest restore point in Azure before planning recovery. The effective settings and a successful restore have not been independently verified. Local Docker volume backups do not cover this database.

| Operator check | Recommended response |
|---|---|
| HTTPS and `GET /api/v1/health` | Expect HTTP 200 and `UP`. Investigate TLS, proxy routing, container health, private DNS, database connectivity and Redis in that order. A green health check does not exercise Gmail or Razorpay. |
| Available RAM, memory pressure, ZRAM use, OOM events, burstable CPU credits, disk I/O and free space | Keep builds off the VM, bound logs and check JVM and Redis usage together. Compare sustained pressure with the [recovery observations](PHASE10B_DEPLOYMENT_REPORT.md#availability-incident-and-recovery). |
| Container health and restart counts | Check the frontend, backend and Redis individually. After an interruption, verify internal health, then public TLS, the catalog and API health. Record symptoms before restarting services. |
| Aging holds, deferred events, open payment cases and SMTP failures | Review worker delays and provider evidence. Reconcile ambiguous outcomes before retrying. Avoid logging raw requests, tokens, recipient data or identifiers. |
| Recovery rehearsal | Verify managed backup retention and the available restore window. Restore to a separate private server, check Flyway history and inventory consistency and exercise sign-in with isolated accounts. Disable outbound integrations on the restored copy. Record recovery time and data loss before claiming recoverability. |
| Rollback | Retain previous image digests and restricted configuration. Verify schema compatibility before reverting images. For incompatible schema changes, rehearse recovery on an isolated copy before any cutover. |

These are operating recommendations. The [deployment report](PHASE10B_DEPLOYMENT_REPORT.md) identifies the checks actually completed.
