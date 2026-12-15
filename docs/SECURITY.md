# Security and maintenance

## Trust boundaries

- BCrypt hashes remain server-side. Authentication responses return explicit profile and session DTOs. JWT verification fixes HS256 and checks issuer, audience, subject, issuance, lifetime, optional not-before and expiry. Default lifetime is 900 seconds. Use a unique high-entropy Base64 key of at least 32 decoded bytes. Logout clears the browser session and private cache. A previously copied token can survive until expiry.
- The API resolves current account eligibility and roles from MySQL. Unlisted routes are denied. Controllers derive the customer or vendor from authentication. Cross-owner reads and writes return an inaccessible resource response. Administrative approval, case decisions and moderation require ADMIN.
- The SPA uses in-memory bearer tokens, no credential cookies and same-origin API requests. There is no permissive CORS policy. CSRF is disabled for this stateless design. Revisit CSRF before adding cookie authentication. Production disables springdoc and does not load the dev bootstrap. Nginx denies Swagger and Actuator paths.
- DTO requests are capped at 256 KiB before parsing, including when no length header is supplied. Bean Validation and server pricing constrain writes. SQL values are parameterized. React displays review content as text. HTTPS image links load in the browser without backend fetching. External hosts may observe a viewer’s IP. Review and limit external hosts before public hosting.
- [Rate limits](PHASE8_TEST_REPORT.md#request-limits) use authenticated IDs or the servlet peer address, ignoring arbitrary forwarding headers. Sign-in also applies the same limit to a SHA-256 digest of the normalized email across peers. Sign-in and registration always retain the peer limit. Creating payment orders and verifying callbacks share the order quota. Behind Nginx anonymous requests can share one quota. Configure a trusted gateway limit per client before public launch. Redis failure switches to bounded process-local counters. Inventory stays in MySQL.
- Razorpay is Test Mode only. Only the test key ID and checkout fields belong in the browser. The API limits webhook bodies to 64 KiB and compares HMAC-SHA256 over the raw bytes before parsing. It checks event identity, order, amount, currency and capture evidence. Webhooks are excluded from ordinary user throttling. Limit connection volume at ingress without dropping legitimate retries. Keep the receipt, financial effect and booking transition in the database. Do not log raw bodies or secrets.

## Current dependency assessment

The [15 December local review](PROGRESS.md#local-release-review--15-december-2026) checked 133 Maven runtime coordinates and the npm dependency tree. Trivy checked the previously built deployment images. Rebuild and reassess the current source before staging. These checks have limited scope and depend on the advisory databases available at scan time.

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
