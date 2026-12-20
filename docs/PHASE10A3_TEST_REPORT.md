# Phase 10A.3 local verification

The candidate extends the [restricted Gmail review](PHASE10A2_TEST_REPORT.md#restricted-gmail-delivery). All results here are local. No external checkout, webhook delivery, GitHub CI or Azure deployment was performed for this candidate.

## Regression results

Maven Wrapper `verify` finished with **73 passed, zero failures, errors or skips**. The first attempt used a registration fixture that failed input validation before the throttle. The complete run passed after fixing the fixture.

| Suite | Passed | Evidence |
|---|---:|---|
| RentalBookingTest | 10 | 100 competing requests produced one booking, 99 conflicts, three claimed days and no duplicates or orphans. |
| TokensTest | 2 | Token policy |
| InfrastructureTest | 20 | MySQL and Redis, registration races, role checks, catalog ownership, OTP, single-use recovery, session revocation, vendor decisions and shared quotas |
| MailDeliveryTest | 5 | SMTP settings, recipient policy, rendering, quota outage and transport failure |
| PaymentIntegrationTest | 35 | Simulated gateway, signatures, replay, appointments, quotations and transactional notices |
| UpgradeTest | 1 | Database upgrade |

Fifty appointment attempts created one active claim and 49 conflicts. Fifty signed webhook deliveries received acknowledgements and produced one financial effect, one payment and one confirmation notice. These tests used isolated infrastructure and simulated payment evidence.

The frontend passed `npm ci`, ESLint, TypeScript and the production build. npm audit reported zero known vulnerabilities. The OSV query returned no matches for 141 Maven runtime coordinates. These checks exclude development tools outside the resolved dependency sets.

## Delivery and deployment evidence

- The isolated deployment ran MySQL, Redis, the backend, Nginx and Mailpit with five healthy containers. HTTP checks covered catalog access, proxied health, disabled checkout, blocked Swagger, matching new and duplicate registration responses, denial before verification, single-use Mailpit OTP, successful sign-in and customer denial on admin and vendor routes.
- Mailpit and test doubles covered account recovery across roles, vendor decisions, service quotations, cancellation and combined booking/payment confirmation. The concurrent Redis test admitted six of 16 Gmail alias attempts and checked the peer, actor and global limits. The daily counter and expiry were checked without sending real messages. See [limits and failure handling](SECURITY.md#outbound-mail-limits).
- The separate local review stack retained its original data. Only its backend received the multi-user SMTP override. All five services reported healthy. Registration and both direct and proxied health endpoints responded with HTTP 200. SMTP authentication and required STARTTLS were configured. Razorpay remained in Test Mode. No automated email was sent through Gmail.
- The owner previously confirmed Gmail inbox receipt during password recovery. The owner subsequently confirmed registration OTP delivery and successful verification on a second Gmail account. The review backend recorded two verification-message acceptances. These aggregate events contain no address attribution. External receipt of business messages remains unverified. SMTP acceptance alone cannot establish inbox delivery. Use [the review procedure](AUTHENTICATION_RECOVERY.md#private-gmail-setup).

## Security checks

Trivy 0.77.0 scanned AMD64 OS packages against the same refreshed database on 19 December 2026. No severity exclusions were applied.

| Deployment image | Critical | High | Medium | Low |
|---|---:|---:|---:|---:|
| Backend | 0 | 0 | 0 | 0 |
| Nginx | 0 | 0 | 0 | 0 |
| Redis | 0 | 0 | 0 | 0 |
| MySQL with cached package layer | 0 | 8 | 0 | 0 |
| MySQL rebuilt without cache | 0 | 0 | 0 | 0 |

The eight matches represented six CVEs. CVE-2026-146838 affected three glibc packages. libxml2 accounted for CVE-2026-137067, CVE-2026-137068, CVE-2026-137072, CVE-2026-137073 and CVE-2026-137075. The existing build installed Oracle updates to glibc 2.34-290.0.1.el9_9.3 and libxml2 2.9.13-18.el9_9.2 when rebuilt without cache. Use the [fresh build procedure](CLOUD_DEPLOYMENT.md#private-startup) and rescan before hosting. These results apply to the scanned deployment images only. They do not cover all JRE or native code, the Docker host, development containers or ARM64.

Gitleaks found no frontend bundle matches. Its history scan flagged one generic key in the original example environment file at a0264d7, line 17. Inspection confirmed an empty assignment. The rule remains enabled. Local credentials, private overrides and verification artifacts remain outside Git. Scans cannot guarantee absence of sensitive material.

## Remaining gates

Review the local release and authorize publication before remote CI. For hosting, confirm [credit, quota and sizing](AZURE_READINESS.md), enforce client limits at a trusted proxy, test the backup restore and verify external HTTPS delivery in Test Mode. SMTP is best effort. Suppressed or failed messages have no durable retry queue.
