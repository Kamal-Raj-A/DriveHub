# Phase 10A · Security remediation and deployment evidence

13–14 December 2026 · Development branch `phase10/cloud-readiness` from [published Phase 9](https://github.com/Kamal-Raj-A/DriveHub/commit/bb1ee370a8c720ca1db18768097810b2c8517372). The [earlier green CI run](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49131631946) only covers that baseline. The deployment checks ran locally. No cloud account, infrastructure, DNS, TLS endpoint, live payment or webhook ingress was created.

## Framework decision

The three open matches affected Spring Framework 6.2.19. Spring lists 6.2.20 under enterprise support and 7.0.9 as the first fixed open-source 7.0 release for each issue. Applying individual Framework 7 jars to Boot 3 would break dependency alignment. [Boot 4.2.0 GA](https://spring.io/blog/2026/11/19/spring-boot-4-2-0-available-now/) supports [Java 21](https://docs.spring.io/spring-boot/system-requirements.html) and manages Framework 7.1.0. We followed the [migration guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide) and removed the five Phase 9 version overrides. Staying on 3.5 would require maintained commercial dependencies and a separate regression cycle.

| Spring advisory | Original component and potential impact | Migrated result |
| --- | --- | --- |
| [CVE-2026-59281](https://spring.io/security/cve-2026-59281/) · GHSA-549f-4rpc-3rw9 | spring-web, escaped binding errors and reflected XSS | 7.1.0, outside affected ranges |
| [CVE-2026-47890](https://spring.io/security/cve-2026-47890/) · GHSA-j9f9-w8pj-32f8 | spring-webmvc, SSE view fragment corruption | 7.1.0, outside affected ranges |
| [CVE-2026-47884](https://spring.io/security/cve-2026-47884/) · GHSA-pc63-qcmh-9cmg | spring-webmvc, XSLT view processing | 7.1.0, outside affected ranges |

### Compatibility and audit scope

- Boot 3.5.16 → 4.2.0. Use modular MVC, resource server, Flyway and MVC test starters. Spring Security 7.2.0 retains explicit JWT validation, live roles, ownership and deny-by-default routes. Migrate the default security auto-configuration exclusion, Actuator health types and web error properties. [Springdoc 3.3.0](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot) replaces 2.8.17.
- Spring Data JPA and Redis 4.2.0, Hibernate 7.4.15.Final, Connector/J 26.10.0, Lettuce 7.8.0.RELEASE. MapStruct 1.6.3 remains the compile-time mapper. Flyway core and MySQL 12.11.0 replace 11.7.2. No applied SQL changed and no new schema is needed.
- Jackson 3.1.8 replaces Jackson 2 in application code. Jackson exceptions now cover invalid cached JSON, image data, provider replies and signed webhook parsing. The Razorpay adapter still uses the JDK HTTP client, SHA-256 HMAC over raw bytes and the existing locked ledger. Payment tests use fixtures. The hosted checks in the [Phase 9 report](FINAL_TEST_REPORT.md) predate this migration.
- Testcontainers 2.0.5 replaces 1.21.4. Use its MySQL package and prefixed test artifacts with Boot-managed JUnit Jupiter. The Maven Wrapper and Java 21 baseline are unchanged.
- PowerShell 7 `./scripts/audit-runtime.ps1` against OSV returned **3 matches across 110** baseline Maven coordinates and **0 across 133** migrated coordinates. No exclusions were added. This covers public runtime coordinates only. It excludes test/build tools, operating systems and source-level issues.
- [ESLint 9 reached end of support](https://eslint.org/version-support/). Updated ESLint 9.39.2 → 10.17.0, @eslint/js 9.39.2 → 10.0.1 and eslint-plugin-react-hooks 7.0.1 → 7.1.1 for the new peer range. TypeScript ESLint 8.75.0 supports this major. Clean installation, full and production npm audits, lint, TypeScript and Vite build passed on Node 22.18.0. Both audits returned **0 before and after**. The frontend has no separate test script.

## Regression evidence

The 13 December Java 21 Wrapper run (`cd backend`, then `.\mvnw.cmd -B -ntp verify`) passed the original 46 tests. The final run passed **48 with zero skips, failures or errors**. Counts were 10 rental, 2 token, 9 infrastructure, 26 payment/service and 1 upgrade. Added tests reject extra registration fields and cross-origin access to the admin dashboard, and reject malformed signed JSON without recording a webhook. The upgrade test also validates and restarts at V6. The subsequent MySQL image change did not alter Java or frontend sources.

| Scenario | Observed result |
| --- | --- |
| 100 concurrent rentals | 1 created, 99 conflicts, 3 days held, no duplicate, partial or orphan claims |
| 50 service requests | 1 created, 49 conflicts, one slot claim, no orphan |
| 50 signed deliveries | 50 acknowledgements, one receipt, one financial effect, one confirmation notice |
| Access controls and lifecycle | Login, role changes, ownership, cancellation, expiry and late capture passed |
| Engagement and resilience | Review races, notifications, analytics, Redis quotas, forwarding-header handling and local fallback passed |

These are correctness checks in one application process. Expected uniqueness errors and connection warnings from stopped test databases occurred. Frontend reproduction from `frontend/` uses `npm ci`, `npm audit`, `npm audit --omit=dev`, `npm run lint`, `npm run typecheck` and `npm run build`.

### Isolated AMD64 deployment

- All four services healthy. Only Nginx published a port at 127.0.0.1:18107. API, web, MySQL and Redis process UIDs were 10001, 101, 999 and 999. New storage started with zero users and roles. A disposable operator received 403 on the dashboard before the [one-time grant](CLOUD_DEPLOYMENT.md#first-administrator), then 200. Repeating the grant inserted zero rows.
- Home, /cars, health and both public catalogs returned 200. Swagger, API docs and Actuator returned 404 through Nginx. Anonymous dashboard access returned 401. The test origin received no allow-origin header. After API restart V6 required no migration and one user with two roles remained.
- Fresh schema and V5 → V6 passed. A second private rehearsal created V6 using the earlier Boot 3.5.16/Flyway 11.7.2 image, added a fixture, then started Boot 4.2.0/Flyway 12.11.0. The six checksums validated, the fixture remained and no migration ran. The old MySQL 8.1 tested-ceiling warning was absent. Both isolated stacks were stopped with volumes retained. Development data and credentials stayed separate.

## Container evidence

Docker manifest lists included linux/arm64 for both Temurin 21 Jammy stages, Node 22 Alpine, Alpine 3.24, MySQL 8.4 and Redis 7.4.12 Alpine. The frontend now installs Nginx 1.30.9 from Alpine. [Nginx advisories](https://nginx.org/en/security_advisories.html) include a resolver issue relevant to proxy DNS. Node and Java build on the builder platform. Rollup and Tailwind use build-time binaries. Only static files and the JVM archive move to runtime. The Java runtime tree contained no required x86-only classifier. Native Node builds on A1 still need verification.

Trivy 0.77.0 with its 13 December database counted HIGH and CRITICAL OS package matches per image, including repeats across packages. No ignore list. The original ARM64 base scans were:

| Base | High | Critical | Action |
| --- | ---: | ---: | --- |
| Temurin JDK 21 | 3 | 0 | Upgrade Ubuntu packages in builder |
| Temurin JRE 21 | 3 | 0 | Upgrade libc and locales |
| Node 22 Bookworm slim | 24 | 1 | Replace build base with Node Alpine |
| Nginx unprivileged stable Alpine | 28 | 5 | Replace with upgraded Alpine and patched non-root Nginx |
| MySQL 8.4 | 28 | 0 | Update OpenSSL and zstd packages |
| Redis 7.4.7 Alpine | 21 | 2 | Use 7.4.12 and upgrade Alpine packages |

Before package upgrades the replacement Node, Alpine and Redis bases showed 0, 7 and 7 high/critical matches respectively. Trivy warned about incomplete Alpine 3.25 lifecycle metadata for the Node builder. The legacy local development and disposable test images are outside the release-image results. Keep those private. No claim is made about every lower severity, build tool, compiled component or future advisory.

### Final image checks

All four AMD64 deployment images and all four ARM64 deployment images returned **zero high and zero critical OS matches** under the same Trivy database. The larger image archives were scanned through native binary pipes when a Windows bind mount timed out. ARM MySQL uses the same base digest but installs four Oracle-signed aarch64 RPMs with SHA-256 pins after the full emulated repository refresh was interrupted. The build verified all four signatures. AMD64 retains microdnf and the rebuilt filesystem layer hashes matched the tested image. Refresh the RPM pins with every MySQL review. Other OS upgrades resolve at build time, so record the final image digests and rescan each build.

Buildx on AMD64 completed all four ARM64 builds. Under emulation Java reported 21.0.13.1, Nginx 1.30.9 passed its configuration test, Redis reported 7.4.12 and MySQL reported 8.4.13. A separate emulated MySQL process with temporary storage and no external networking disabled native AIO automatically and completed a local SQL check returning 8.4.13, aarch64 and 1. Check I/O support again on the native host. These component checks do not establish full-stack operation or performance on Ampere hardware.

Repeat locally from the root with Docker Buildx and a current Trivy database. No registry push is needed.

```bash
docker buildx build --load --platform linux/arm64 -t dh-arm-api backend
docker buildx build --load --platform linux/arm64 -t dh-arm-web frontend
docker buildx build --load --platform linux/arm64 --target database -t dh-arm-db infra
docker buildx build --load --platform linux/arm64 --target cache -t dh-arm-cache infra
for image in dh-arm-api dh-arm-web dh-arm-db dh-arm-cache; do
  trivy image --image-src docker --scanners vuln --pkg-types os --severity HIGH,CRITICAL --exit-code 1 "$image" || exit 1
done
```

## Decision

Plan a separately approved private trial on a suitable AMD64 or ARM64 host. Verify offer eligibility, capacity and all chargeable resources first. Use the [deployment plan](CLOUD_DEPLOYMENT.md) for resource estimates, fresh credentials, restricted access, role initialization and recovery. Before public exposure require native startup and regression tests, updated image and dependency scans, working backup restore, trusted edge rate limiting, TLS renewal, monitoring and operator approval. External Test Mode webhook delivery and independent accessibility review remain outstanding. [Main CI](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/49493680981) subsequently passed 48 tests and all frontend checks on commit bd253cc.
