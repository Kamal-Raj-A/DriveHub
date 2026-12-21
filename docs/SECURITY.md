# Security and maintenance

## Hosted demo

The [Azure deployment](AZURE_DEMO.md) uses Caddy with automatic HTTPS, restricted SSH, private database networking and separate migration and application identities. The [public checks](PHASE10B_DEPLOYMENT_REPORT.md#read-only-public-checks) cover only the named paths. Check proxy trust, quotas, certificate renewal and recovery independently. Never share hosted accounts, raw webhook payloads or screenshots of active challenges.

## Trust boundaries

- BCrypt hashes remain server-side. Authentication responses return explicit profile and session DTOs. JWT verification fixes HS256 and checks issuer, audience, subject, issuance, lifetime, optional not-before and expiry. Default lifetime is 900 seconds. Use a unique high-entropy Base64 key of at least 32 decoded bytes. Logout clears the browser session and private cache. A previously copied token can survive until expiry.
- The API resolves current account eligibility and roles from MySQL. Unlisted routes are denied. Controllers derive the customer or vendor from authentication. Cross-owner reads and writes return an inaccessible resource response. Administrative approval, case decisions and moderation require ADMIN.
- The SPA uses in-memory bearer tokens, no credential cookies and same-origin API requests. There is no permissive CORS policy. CSRF is disabled for this stateless design. Revisit CSRF before adding cookie authentication. Production disables springdoc and does not load the dev bootstrap. Nginx denies Swagger and Actuator paths.
- DTO requests are capped at 256 KiB before parsing, including when no length header is supplied. Bean Validation and server pricing constrain writes. SQL values are parameterized. React displays review content as text. HTTPS image links load in the browser without backend fetching. External hosts may observe a viewer’s IP. Review image sources and restrict untrusted hosts.
- [Rate limits](PHASE8_TEST_REPORT.md#request-limits) use authenticated IDs or the servlet peer address, ignoring arbitrary forwarding headers. Sign-in also applies the same limit to a SHA-256 digest of the normalized email across peers. Sign-in and registration always retain the peer limit. Creating payment orders and verifying callbacks share the order quota. Behind Nginx anonymous requests can share one quota. Verify client limits at the edge and reject untrusted forwarding headers. Redis failure switches to bounded process-local counters. Inventory stays in MySQL.
- Razorpay is Test Mode only. Only the test key ID and checkout fields belong in the browser. The API limits webhook bodies to 64 KiB and compares HMAC-SHA256 over the raw bytes before parsing. It checks event identity, order, amount, currency and capture evidence. Webhooks are excluded from ordinary user throttling. Limit connection volume at ingress without dropping legitimate retries. Keep the receipt, financial effect and booking transition in the database. Do not log raw bodies or secrets.

## Current dependency assessment

See the [Phase 10A.3 verification report](PHASE10A3_TEST_REPORT.md) for the latest AMD64 package scans and dependency checks. Earlier snapshots below document the base image selection and ARM64 limitations.

### Runtime selection · 18 December 2026

Use the digest-pinned [Temurin images](../backend/Dockerfile) for the two deployment targets. AMD64 uses Alpine 3.24 with vendor updates. ARM64 keeps Ubuntu 22.04 with vendor updates. The unchanged Jammy JDK builder contributes only the application JAR. Both targets run as 10001 and check the fixed loopback Actuator URL for UP. Rebuild with fresh package indexes and rescan each target before staging. Digest pins identify the bases, while subsequent package upgrades can change the output.

[Temurin 21 LTS](https://adoptium.net/support/) has a support horizon of at least September 2031. Track [Alpine main](https://alpinelinux.org/releases/) through June 2028 and replace or re-evaluate [Jammy](https://ubuntu.com/about/release-cycle) before standard maintenance ends in 2027. Docker Official Images mapped the [Alpine recipe](https://github.com/adoptium/containers/blob/717fd25f8e0008b474f813353a9608ff01ad64ea/21/jre/alpine/3.24/Dockerfile) to the Adoptium project. Registry indexes included AMD64 and ARM64 for Temurin, [Google Distroless](https://github.com/GoogleContainerTools/distroless) and [Azul Zulu](https://docs.azul.com/core/install/linux-ca-docker). Publisher and digest checks did not independently verify image signatures.

Trivy 0.77.0 used one offline DB snapshot updated 18 December at 01:19:06 UTC. Scans used saved images with OS package inventories, no exclusions and no severity filter. Counts are package/advisory matches. A CVE may affect multiple packages. The first row gives historical context and used the earlier database.

| Java 21 image or control | OS packages | Critical | High | Medium | Low | Unknown | Distinct CVEs |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Original AMD64, 15 December | 143 | 0 | 0 | 45 | 22 | 0 | 38 |
| Same original AMD64, rescanned | 143 | 0 | 0 | 47 | 24 | 0 | 43 |
| Patched Jammy AMD64 control | 143 | 0 | 0 | 43 | 22 | 0 | 37 |
| Temurin Alpine 3.24 AMD64 base | 73 | 0 | 19 | 22 | 13 | 0 | 28 |
| **Final AMD64 backend** | 73 | 0 | 0 | 0 | 0 | 0 | 0 |
| Patched Alpine 3.24 ARM64 trial | 73 | 0 | 7 | 6 | 3 | 0 | 6 |
| **Final ARM64 backend** | 143 | 0 | 0 | 43 | 22 | 0 | 37 |
| Patched Temurin UBI 9 Minimal, each architecture | 149 | 0 | 3 | 178 | 216 | 0 | 234 |
| Temurin UBI 10 Minimal AMD64 base | 155 | 0 | 0 | 0 | 0 | 0 | 0 |
| Distroless Java 21 Debian 13 nonroot AMD64 | 25 | 0 | 9 | 32 | 21 | 4 | 41 |
| Zulu Alpine AMD64 base | 33 | 0 | 3 | 3 | 3 | 0 | 3 |
| Patched Zulu Alpine AMD64 | 33 | 0 | 0 | 0 | 0 | 0 | 0 |

Temurin Alpine retains the JRE distribution, reduces installed packages and removes several affected utilities and glibc on AMD64. Patched Zulu also scored well, with a distribution change. Distroless would require a different probe. UBI 10 had more packages and its zero count needs independent confirmation of [Red Hat content mapping](https://trivy.dev/docs/latest/coverage/os/rhel/). The patched ARM64 Alpine 3.23 and 3.22 controls still had 10 and 11 high matches respectively.

### Fixes and exposure

- The refreshed original scan identified six fixable matches in dpkg, perl-base and wget. Updated Jammy AMD64 packages 1.21.1ubuntu2.7, 5.34.0-3ubuntu1.13 and 1.21.2-2ubuntu1.6 respectively addressed these. The final ARM64 results match the patched Jammy control by CVE and package. Trivy supplied no fixed version for those 65 matches. Ubuntu reports a [deferred OpenSSL fix](https://ubuntu.com/security/CVE-2026-121481) and [SQLite work in progress](https://ubuntu.com/security/CVE-2026-145576). Monitor vendor updates and rebuild when published.
- AMD64 Alpine updated BusyBox to 1.37.0-r35 and sqlite-libs to 3.54.1-r1. The ARM64 3.24 indexes checked offered r32 and r0 respectively. The six CVEs affect wget, shell/awk handling and SQLite recovery. The fixed loopback probe uses no FTP resume or variable URL. The application uses MySQL and does not invoke SQLite recovery or run user scripts. Keep the ARM64 Alpine trial out of deployment until packages catch up.
- On AMD64 the running JVM mapped musl and JDK libraries. No system OpenSSL, SQLite or GnuTLS mapping appeared in that sample. Razorpay uses Java HTTP and JSSE. Shell utilities execute during builds and health checks. A process snapshot cannot rule out later native loads, transitive use or local attack paths. Check new native dependencies for musl compatibility.
- On ARM64 the JVM loads glibc and the health check runs a fixed shell command. Treat both as exposed locally. No application path was identified for native CP949 conversion, attacker-controlled shell patterns or SQLite statements. The remaining utility and library advisories still require review if inputs, integrations or installed software change.
- The older AMD64 web and Redis images each gained 6 high, 6 medium and 3 low BusyBox-family matches (5 CVEs per image). Fresh builds with the existing package upgrades cleared them. The unchanged MySQL image also returned zero. No new scan of the other ARM64 services was performed.
- [Alpine advisory coverage](https://trivy.dev/docs/latest/coverage/os/alpine/) differs from Ubuntu and excludes some statuses, including deferred fixes. Zero matches cannot establish that all prior issues were fixed or that the JRE itself is clean. OS scans exclude application bytecode, build stages and the host kernel. OSV returned no advisories for 133 Maven runtime coordinates and npm audit returned zero. Refresh all checks on the exact release images. Residual risk needs an owner decision before publication or deployment.

## Phase 10A update

The [remediation report](PHASE10A_REPORT.md) supersedes the dependency findings below for the published Phase 10A release. Spring Framework 7.1.0 replaces the affected 6.2.19 runtime. Repeat audits against each release candidate before exposure.

## Historical Phase 9 dependency review · 13 December 2026

Clean npm installation and full and production-only audits reported zero known findings. Phase 10A subsequently replaced the deprecated ESLint 9.39.2 toolchain. CI uses the lockfile. These checks cannot establish absence of vulnerabilities.

Run `./scripts/audit-runtime.ps1` in PowerShell 7 with Java 21. The script resolves the Maven runtime tree and submits public library coordinates to OSV. It excludes project classes, test tools, plugins and container packages. The release audit found 26 advisory matches across 110 runtime coordinates initially. Aligned Tomcat 10.1.63, Netty 4.1.142.Final, Jackson 2.23.1, Log4j 2.26.1 and Commons Lang 3.22.0 overrides reduced that to three matches. The remaining three matches applied to that release.

The Phase 9 runtime tree resolved both `org.springframework:spring-web` and `org.springframework:spring-webmvc` to **6.2.19**. Each advisory below includes **6.2.0 through 6.2.19** in the affected branch. The severity is the upstream advisory rating. Exploitability in this deployment remains unconfirmed.

| Dependency and advisory | Potential impact | Evidence from this application |
| --- | --- | --- |
| spring-web · [GHSA-549f-4rpc-3rw9](https://github.com/advisories/GHSA-549f-4rpc-3rw9) · CVE-2026-59281 · Moderate | Reflected script injection when rendering HTML-escaped binding errors through the no-argument field-error accessors | The exception handler produces JSON problem details. The React client renders strings as text. No EscapedErrors view or matching field-error rendering was found. |
| spring-webmvc · [GHSA-j9f9-w8pj-32f8](https://github.com/advisories/GHSA-j9f9-w8pj-32f8) · CVE-2026-47890 · Critical | Corruption of server-sent event streams when rendering view fragments | Notifications poll an authenticated JSON endpoint. No SSE emitters, event-stream media types or fragment views were found in application code. |
| spring-webmvc · [GHSA-pc63-qcmh-9cmg](https://github.com/advisories/GHSA-pc63-qcmh-9cmg) · CVE-2026-47884 · Critical | Server-side request forgery or code execution in affected XSLT view configurations | Application controllers use explicit REST paths and DTOs. SPA fallback is in Nginx. No XsltView or implicit wildcard MVC view rendering was found. |

These three findings remained open at Phase 9. The migration and regression checks are recorded above. [Spring Boot 3.5.16 ends open-source support for this line](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/). The old Flyway 11.7.2 release warned that MySQL 8.4 exceeds the tested ceiling of 8.1. The [Redgate driver page](https://documentation.red-gate.com/flyway/reference/database-driver-reference/mysql) does not establish a drop-in replacement for this dependency set. Keep testing fresh and upgrade paths on each update.

## Secrets and incident response

Hibernate JDBC diagnostics can include rejected values in duplicate-key messages. The application disables that logger and reports unexpected API failures by request ID and type. Keep local configuration in the ignored root .env. Never commit private files, payment identifiers, dumps or browser traces. Anything under VITE_ is public. Use restricted deployment credentials outside the checkout. Never post a token or raw scanner finding in a public issue. If compromised, stop publication, revoke the material, rotate affected keys, invalidate sessions, review access and coordinate any history cleanup with the repository owner. Reconcile provider transactions independently. See [deployment and restore](DEPLOYMENT.md).

## Phase 10A.2 controls

[Account security](AUTHENTICATION_RECOVERY.md) adds email-bound challenges, per-account and peer throttling, and a persisted version check for bearer tokens. Changing or resetting the password invalidates outstanding sessions. Normal logout still clears only the local session. Protect the signing key since the application also uses it with a distinct challenge prefix. Keep mail bodies, fragments, credentials, request payloads and the local catcher out of telemetry.

Only explicitly configured Test Mode keys can be used. Checkout availability reports configuration only. Verify capture evidence server-side for all three reservation paths. Payment-case simulation sends no funds. A receipt requires an applied payment and booking ownership. Never publish receipts, demo login files or inbox captures. See [Phase 10A.2 verification and limits](PHASE10A2_TEST_REPORT.md). Historical container scans apply to their original images.

## Transactional email

Use [private SMTP configuration](AUTHENTICATION_RECOVERY.md#private-gmail-setup). Restrict access to backend environment files and the Docker daemon. Do not collect message bodies, mail debug traces, SMTP credentials or recovery URLs. Test with a single allowed mailbox. Revoke exposed credentials and monitor sender quotas during hosted use.

## Outbound mail limits

For external SMTP, one Redis script uses server time and expiring sorted sets. It charges all applicable rolling quotas together before a send attempt. Rejected reservations consume no additional budget. Failed SMTP attempts count. Access or script failure prevents sending and leaves committed application state intact. Keep Redis persistence enabled and monitor availability and memory. Lost quota data resets the counters.

| Scope | Maximum attempts |
|---|---|
| Servlet peer, if present | 10 per minute |
| Authenticated actor, if present | 20 per hour across recipients |
| Recipient | 6 per 10 minutes and 15 per 24 hours |
| Application | 30 per hour and 100 per 24 hours |

These are demo safeguards, independent of the provider quota. Normalized addresses and IPs are hashed for keys. The recipient quota groups Gmail dot variants, plus aliases and googlemail.com. Address normalization for user identity is unchanged. Only application-generated events reach the sender. Synthetic reserved domains are excluded from SMTP. Workshop and vehicle text supplied by users remains in-app. There is no general-purpose send endpoint or replay of previously suppressed mail.

Anonymous signup has a 15/minute peer limit and a separate four/minute normalized address limit. Resend and password recovery each have four/minute address limits and share the security route peer limit. The hosted edge should also apply per-client IP limits. The local Nginx proxy shares one backend peer quota across browsers. Never trust arbitrary forwarding headers. The fixed registration response removes the explicit address-existence signal. Timing differences and distributed abuse still require monitoring.

If a code does not arrive, wait for the cooldown and request another after service or budget recovery. The after-commit transport has no durable retry queue. Keep SMTP event details and Redis credentials private. See [hosted email operations](AZURE_DEMO.md#database-changes-and-delivery).
