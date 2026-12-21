# Phase 10B · Azure deployment verification

**21 December 2026** · [Live application](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com) · [Azure topology](AZURE_DEMO.md) · [Local installation evidence](DEMO_INSTALLATION.md)

The hosted customer journey reached a confirmed rental in Razorpay Test Mode. Public HTTP checks, owner-operated acceptance tests and isolated CI exercises provide different kinds of evidence.

## Read-only public checks

The documentation review used anonymous HTTPS GET requests. It did not create accounts, reserve inventory, submit webhooks or initiate checkout.

| Path | Initial response |
|---|---|
| [Homepage](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com/) | HTTP 200, DriveHub HTML |
| [Vehicle catalog page](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com/cars) | HTTP 200, DriveHub HTML |
| [Vehicle catalog API](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com/api/v1/cars) | HTTP 200, JSON with an `items` field |
| [API health](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com/api/v1/health) | HTTP 200, `status` was `UP` |
| `/actuator/health` | HTTP 404 |
| `/swagger-ui/index.html` | HTTP 404 |

## Availability incident and recovery

The initial checks began at 16:54 IST. Timeouts recurred at 17:01. From 17:08 to 17:14, all 30 attempts from one network reached TCP port 443 but timed out before TLS completed. The owner also reported unreliable SSH and internal health timeouts while Caddy remained active.

The owner restarted the VM and reported the following observations. The VM exposed 836 MiB of RAM to the OS.

| Measurement | Before restart | After restart |
|---|---|---|
| Available RAM | 125 MiB | 333 MiB |
| Load average | 20.65 | 0.24 |
| Memory pressure (full, 60-second average) | 45.77% | 0.44% |
| ZRAM | Approximately 100% used | Approximately 251 MiB stored in 105 MiB of physical memory |
| Disk reads | Elevated | No comparable measurement |
| Public HTTPS | Requests timed out | Homepage loaded and API health returned `UP` |

After restart, the frontend and backend containers were healthy and Redis was running. The previous-boot diagnostic output contained no matching out-of-memory messages. The restart restored service. The triggering process and root cause remain unknown. Continue [resource and availability monitoring](AZURE_DEMO.md#operating-limits-and-recovery).

## Post-recovery public verification

On 21 December 2026 from 21:31:39 to 21:36:30 IST (UTC+05:30), one client made five sequential rounds of six anonymous GET requests, starting 70 seconds apart. Each request had a 7-second connection limit and a 12-second total limit. Five additional requests checked redirects and access restrictions. **All 35 checks matched expectations, with zero failures.**

| Public path | Response in all five rounds | Elapsed time |
|---|---|---|
| `/` | 200, DriveHub HTML | 174–298 ms |
| `/cars` | 200, DriveHub HTML | 138–210 ms |
| `/api/v1/cars` | 200, JSON with an `items` array | 124–216 ms |
| `/api/v1/health` | 200, JSON status `UP` | 116–187 ms |
| `/login` | 200, DriveHub HTML | 113–418 ms |
| `/register` | 200, DriveHub HTML | 117–162 ms |

The median across these 30 responses was 158 ms. HTTP on the root path redirected to the same HTTPS host with 308 in 152 ms. GET requests to `/actuator/health`, `/swagger-ui/index.html`, `/v3/api-docs` and `/api/v1/webhooks/razorpay` each returned 404 (119–165 ms). All 34 HTTPS connections negotiated TLS 1.3 and passed certificate chain and hostname validation. The certificate presented expires on 21 March 2027 at 09:34:43 UTC.

These checks establish reachability during the sample. HTML responses verify the application shell only. No browser interactions or webhook submissions were part of this run.

## Hosted acceptance reported by the project owner

| Workflow | Observed outcome |
|---|---|
| Identity | Customer registration, multi-user OTP delivery, email verification and customer authentication succeeded. |
| Vendor onboarding | The administrator dashboard was accessible. Vendor registration and approval succeeded. |
| Marketplace | A vehicle listing was created and approved. Public catalog images were visible. |
| Rental checkout | A Maruti Suzuki Swift reservation for two days totaling **INR 3,000** reached **CONFIRMED** in the customer account after Razorpay Test Mode checkout. No real funds moved. |
| Webhook boundary | The Test Mode endpoint was configured and enabled. An invalid signature returned HTTP 401. |

**External webhook delivery remains unverified.** A successful checkout can be confirmed through authenticated provider lookup. The rejection test establishes handling of invalid evidence. Neither result identifies the confirmation path for the sample rental. A separate controlled test should correlate an authentic provider delivery with its committed inbox entry, one applied payment and one notification, then verify replay behavior. Keep provider identifiers and message bodies private. See the [isolated procedure](DEPLOYMENT.md#restricted-webhook-acceptance).

## Automated evidence

The [published main workflow](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/50587893811) for [416c33c](https://github.com/Kamal-Raj-A/DriveHub/commit/416c33c6154aa148add3bb5cd461f39daf206d1c) passed 73 backend tests with zero failures, errors or skips. Frontend installation, ESLint, TypeScript and the production build passed. The [contention results](../README.md#verification) used isolated test infrastructure and simulated payment evidence. They establish correctness under the tested races, without measuring Azure capacity.

## Scope still open

The hosted evidence covers rental checkout only. Hosted service appointment checkout, the full workflow matrix, independent external webhook delivery, backup restoration, high availability and production load behavior remain unverified. Earlier local service checkout evidence is scoped to its original environment. This report makes no uptime, throughput or live-payment claim.
