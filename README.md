# DriveHub – Car Rental and Service Booking Platform

DriveHub is a multi-vendor marketplace for car rentals, workshop appointments and repair quotes. A React frontend and a Spring Boot modular monolith coordinate inventory, payments and approvals across independent businesses.

[![Live Demo on Azure](https://img.shields.io/badge/Live_Demo-Open_DriveHub-1262cc?style=for-the-badge)](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com) **[Explore Cars](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com/cars)**

[Hosted demo](#hosted-demo) · [Run locally](#docker-quick-start) · [Preview](#application-preview) · [Architecture](#architecture) · [Test results](#verification) · [Documentation](#documentation)

[![GitHub Actions](https://github.com/Kamal-Raj-A/DriveHub/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Kamal-Raj-A/DriveHub/actions/workflows/ci.yml)
[![Azure deployment](https://img.shields.io/badge/Azure-Hosted-1262cc)](docs/AZURE_DEMO.md)
[![Docker Compose](https://img.shields.io/badge/Docker-Compose-1262cc)](#docker-quick-start)
[![Razorpay Test Mode](https://img.shields.io/badge/Razorpay-Test_Mode-334155)](#payment-verification)

![DriveHub search and service marketplace](docs/screenshots/landing.png)

## Overview

A rental spans several calendar days. A workshop visit occupies one appointment. Both need to stay available while customers browse and become exclusive the moment someone reserves them. DriveHub brings independent fleet owners, workshops and customers together with a shared reservation lifecycle, separate inventory rules and administrator oversight.

## Hosted demo

The demo runs on a single VM. If it is unavailable, [run the local demo](#docker-quick-start). Registration sends a **real verification email**. Razorpay checkout uses **Test Mode** and moves no real money.

1. [Browse cars in Chennai](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com/cars) and compare daily rates.
2. [Register as a customer](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com/register) with an inbox you control.
3. Enter the six-digit code on the verification page, then sign in.
4. Select an available vehicle and dates. The return date is exclusive. Reserve to start a 15-minute hold.
5. Open **My Bookings → Pay Now** and use Razorpay’s simulated success flow. Never enter real payment details.
6. Look for **Confirmed** in **My Bookings** and check **Payment history**.

To explore vendor and administrator screens, use the [local demo accounts](#docker-quick-start). They work only in the isolated Docker project. For source changes and Swagger, use [manual development](docs/LOCAL_DEVELOPMENT.md).

## Engineering highlights

- **Exclusive inventory.** MySQL row locks and unique day or slot claims protect reservations. An idempotency key lets a customer retry a request without creating another hold.
- **Verified payments.** Signed webhooks and provider lookups share the same capture checks. Event deduplication, a unique applied payment and reconciliation cover repeated, late and ambiguous outcomes.
- **Access controls.** Spring Security checks JWTs, current roles and ownership. Email verification and single-use recovery links protect accounts. Redis caches catalog data and enforces request and delivery limits.
- **Deployment and testing.** Docker Compose runs the application tier on Azure with private MySQL connectivity. [GitHub Actions](https://github.com/Kamal-Raj-A/DriveHub/actions/runs/50587893811) ran 73 backend tests and the frontend checks. See the [isolated contention results](#verification).

## Docker Quick Start

Use Docker Desktop in Linux container mode or Docker Engine with a recent Compose v2 plugin supporting additional build contexts and `--wait`. Allow internet access for the first build. Start in a fresh directory. No host Java, Node, cloud account, payment keys or `.env` file is required.

```sh
git clone https://github.com/Kamal-Raj-A/DriveHub.git
cd DriveHub
docker compose -f compose.demo.yml up -d --build --wait
```

Alternatively download the ZIP, extract it and run the last command from the folder containing `compose.demo.yml`. The first build can take several minutes. Two short-lived helpers generate local secrets and populate a fresh schema. They should exit successfully. Five services stay running.

**Open [DriveHub](http://127.0.0.1:18080) · [Mailpit inbox](http://127.0.0.1:18025) · [API health](http://127.0.0.1:18080/api/v1/health)**

Display the generated demo password locally. Use the last line for all preverified examples. Keep it private.

```sh
docker compose -f compose.demo.yml run --rm --no-deps -T init password
```

| Sign in as | Try this first |
|---|---|
| `customer@example.invalid` | Search Chennai, hold a car, cancel the hold and review the completed rental. |
| `traveller@example.invalid` | Compare booking history and the published review with the first customer. |
| `vendor@example.invalid` | Manage the fleet, block dates, publish slots and quote a customer request. |
| `admin@example.invalid` | Check pending vendor and vehicle approvals, moderate a review and inspect analytics. |
| `applicant@example.invalid` | Check the pending application and refresh access after approval. |

Use separate browser profiles for different roles. Register a disposable address to try verification and password recovery. Read messages in **Mailpit**, including reset links. The demo sends no external email. Checkout is disabled. Pending holds can be cancelled or left to expire. Historical fixtures support review and status dashboards without generating payment records.

```sh
docker compose -f compose.demo.yml ps -a
docker compose -f compose.demo.yml logs --tail 50 backend
docker compose -f compose.demo.yml stop
docker compose -f compose.demo.yml up -d --build --wait
```

The `drivehub-demo` project owns its database, cache and key volumes. Keep them together. Use a private computer because local users can access Mailpit and Docker operators can retrieve the shared password. Never expose this configuration or reuse its accounts on a host.

### Local development

Prefer to work in your IDE? Follow the [manual installation and environment reference](docs/LOCAL_DEVELOPMENT.md) for PowerShell 7 and POSIX shells, JDK 21, Node 22, npm, the Maven Wrapper, MySQL, Redis, Mailpit and Swagger. Use a separate checkout for this mode. See [developer Test Mode checkout](docs/LOCAL_DEVELOPMENT.md#make-a-razorpay-test-mode-payment) for your own Razorpay credentials.

## Application preview

| Rent a vehicle | Book maintenance |
|---|---|
| [![Car catalog](docs/screenshots/cars.png)](docs/screenshots/cars.png) | [![Service catalog](docs/screenshots/services.png)](docs/screenshots/services.png) |
| [Vehicle details](docs/screenshots/vehicle.png) · [Rental reservation](docs/screenshots/rental.png) | [Appointment](docs/screenshots/appointment.png) · [Custom request flow](docs/CUSTOM_SERVICE_REQUESTS.md) |

| Customer | Vendor | Administrator |
|---|---|---|
| ![Customer bookings](docs/screenshots/customer.png) | ![Vendor analytics](docs/screenshots/vendor.png) | ![Platform analytics](docs/screenshots/admin.png) |

[Email verification](docs/screenshots/verification.png) · [Custom quotation](docs/screenshots/quotation.png) · [Notifications](docs/screenshots/notifications.png) · [Reviews](docs/screenshots/reviews.png) · [Test Mode confirmation](docs/screenshots/confirmed.png) · [Payment history](docs/screenshots/payment.png)

Screenshots show different local test sessions. The provider results came from a separately configured Test Mode session.

## Features by role

| Role | Capabilities |
|---|---|
| Customer | Verify email, recover or change a password, apply as a vendor, search and filter cars, preview availability, reserve rentals and appointments, request and accept workshop quotes, cancel, check payment history, download receipts, read notifications and review completed bookings. |
| Vendor | Retain customer access after approval. Manage owned vehicles, rates, images, date blocks, services, appointments and custom requests. Track bookings, completion and scoped analytics. |
| Administrator | Decide vendor applications, moderate listings and reviews, monitor bookings and payment cases, inspect request history, review simulated refunds and view platform trends. |

## Architecture

### Azure deployment

```mermaid
flowchart TB
    Browser[Browser] -->|HTTPS| Public[Azure public endpoint]
    Provider[Razorpay Test Mode] -.->|Signed webhook POST| Public
    subgraph VNet[Azure Virtual Network]
        subgraph App[Application subnet]
            subgraph VM[Ubuntu 24.04 LTS VM]
                Caddy[Caddy HTTPS reverse proxy]
                subgraph Compose[Docker Compose]
                    Web[NGINX serves React]
                    API[Spring Boot REST API]
                    Redis[(Redis 7.4)]
                end
                Caddy --> Web
                Web -->|/api/v1| API
                API -->|Isolated network| Redis
            end
        end
        subgraph Data[Database subnet]
            DB[(Azure Database for MySQL Flexible Server 8.4)]
        end
    end
    Public --> Caddy
    API -->|Private DNS and TLS| DB
    API -->|STARTTLS| Gmail[Gmail SMTP]
    API -->|Orders and capture lookup| Provider
```

Caddy terminates HTTPS. NGINX serves the frontend and forwards API requests, including the signed webhook route, to Spring Boot. The dashed arrow shows the configured inbound path. [Deployment evidence](docs/PHASE10B_DEPLOYMENT_REPORT.md) distinguishes a confirmed rental from proof of external webhook delivery.

### Application components

The logical view below shows the self-contained stack and its alternative transports. On Azure, managed MySQL replaces the local database container and Gmail replaces Mailpit.

```mermaid
flowchart LR
    Browser[React in browser] --> N
    subgraph Docker Compose
      N[Nginx] -->|/api/v1| S[Spring Security and JWT]
      S --> B[Spring Boot modular monolith]
      B --> M[(MySQL)]
      B --> R[(Redis)]
      B --> L[Mailpit]
    end
    B -. optional STARTTLS .-> G[Gmail SMTP]
    B -. Test Mode .-> P[Razorpay]
    P -. signed webhook .-> S
```

Nginx serves the React build and proxies API calls. Feature modules check roles and resource ownership. MySQL holds inventory and financial state. Redis caches catalog queries and enforces shared quotas. External payment and SMTP operations run outside inventory transactions.

![Java 21](https://img.shields.io/badge/Java-21-334155)
![Spring Boot 4.2.0](https://img.shields.io/badge/Spring_Boot-4.2.0-334155)
![React 19.2.4](https://img.shields.io/badge/React-19.2.4-334155)
![TypeScript 5.9.3](https://img.shields.io/badge/TypeScript-5.9.3-334155)
![MySQL 8.4](https://img.shields.io/badge/MySQL-8.4-334155)
![Redis 7.4](https://img.shields.io/badge/Redis-7.4-334155)

| Layer | Implementation |
|---|---|
| UI | React 19.2.4, TypeScript 5.9.3, Vite 7.3.8, Tailwind CSS 4.1.18, React Router 7.18.7, TanStack Query 5.90.20, Recharts 3.7.0 |
| API | Java 21, Spring Boot 4.2.0, Spring Security, BCrypt, HS256 JWT, JPA and JDBC, MapStruct 1.6.3, springdoc 3.3.0 |
| Data | MySQL 8.4, Flyway, Redis 7.4 |
| Integrations | Razorpay Test Mode, authenticated SMTP with required STARTTLS, Mailpit 1.35.1 |
| Delivery | Docker Compose, Nginx, Maven Wrapper, npm lockfile, JUnit Jupiter, Mockito, Testcontainers and GitHub Actions CI |

### Database design

```mermaid
erDiagram
    users ||--o{ user_roles : holds
    users ||--o{ account_challenges : verifies
    users ||--o| vendors : owns
    vendors ||--o{ cars : lists
    vendors ||--o{ maintenance_services : offers
    maintenance_services |o--o{ service_slots : schedules
    users ||--o{ bookings : makes
    cars ||--o{ car_days : allocates
    bookings |o--o{ car_days : reserves
    service_slots ||--o| slot_claims : protects
    bookings ||--o| slot_claims : claims
    bookings ||--o| reviews : receives
    bookings ||--o| payment_orders : initiates
    payment_orders ||--o{ payments : records
    users ||--o{ notifications : receives
```

This is a subset of the [schema](docs/DATABASE_DESIGN.md). The [Flyway migrations](backend/src/main/resources/db/migration) also cover workshop requests, quotation options, payment cases, webhook deduplication and audit history.

### Reservation lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> CONFIRMED : Verified capture before deadline
    PENDING --> CANCELLED : Customer cancellation
    PENDING --> EXPIRED : 15 minutes elapsed
    CONFIRMED --> CANCELLED : Before cutoff
    CONFIRMED --> COMPLETED : Completion
```

- **Rentals** use an exclusive return date and at most 30 days. A locked car row serializes inventory changes. A unique car/date key prevents two claims on the same day.
- **Appointments** use a single claim per slot, including accepted workshop quotations. Competing requests must recheck availability under lock.
- **Retries and deadlines** use customer-scoped idempotency keys and database time. Expiration or cancellation releases inventory in the same transaction as the status change. Calendar dates use Asia/Kolkata. Instants use UTC and money uses integer paise.

### Payment verification

```mermaid
sequenceDiagram
    participant C as Customer
    participant A as DriveHub API
    participant P as Razorpay Test Mode
    participant D as MySQL
    C->>A: Request payment order for owned hold
    A->>P: Create order for stored amount
    P-->>A: Order ID
    A-->>C: Checkout parameters
    C->>P: Test checkout
    alt Provider webhook
        P->>A: Event ID and signed raw body
        A->>A: Verify signature and deduplicate event
    else Signed checkout callback
        C->>A: Signed checkout result
        A->>P: Fetch authoritative capture
        P-->>A: Payment evidence
    end
    A->>D: Lock and match order, amount, INR, capture and deadline
    D-->>A: Apply once or route to reconciliation
```

A browser response alone cannot confirm a booking. Late captures go to review. A unique applied payment protects the financial effect even if delivery repeats.

### Email verification and recovery

Registration returns a uniform acknowledgement. A new account must verify a six-digit code before signing in. Recovery uses a single-use link and revokes old sessions after reset. Notifications commit with the business operation. Mail is submitted after commit. [SMTP quotas](docs/SECURITY.md#outbound-mail-limits) cover peer, actor, recipient and global usage. A failed quota check blocks external sending.

## Verification

**Azure demo · 21 December 2026.** A two-day Maruti Suzuki Swift rental for INR 3,000 reached `CONFIRMED` after Razorpay Test Mode checkout. See the [deployment report](docs/PHASE10B_DEPLOYMENT_REPORT.md) for the verification scope.

| Isolated check | Observed result |
|---|---|
| [100 simultaneous rental requests](docs/FINAL_TEST_REPORT.md) | 1 reservation (HTTP 201), 99 conflicts (HTTP 409), 0 unexpected errors and no duplicate days |
| 50 competing appointments | 1 claim, 49 conflicts |
| 50 deliveries of a signed webhook | 50 acknowledgements, 1 payment effect and 1 confirmation notice |

These are isolated correctness checks using disposable infrastructure and simulated payment evidence. They do not measure Azure throughput or latency. See [73-test local evidence](docs/PHASE10A3_TEST_REPORT.md), [browser checks](docs/PHASE10A2_TEST_REPORT.md) and [remote CI runs](https://github.com/Kamal-Raj-A/DriveHub/actions/workflows/ci.yml). The badge tracks main. CI builds and tests on pushes and pull requests. Deployment is separate.

```sh
# From backend/ with Docker running
sh mvnw -B -ntp verify
# PowerShell equivalent
.\mvnw.cmd -B -ntp verify
```

```sh
# From frontend/ (use npm.cmd in PowerShell)
npm ci
npm run lint
npm run typecheck
npm run build
npm audit
```

Testcontainers exercises migrations, upgrades and races against disposable infrastructure. For an additional HTTP smoke test, run `node infra/demo/smoke.mjs` from the repository root with Node 22 and a **fresh, untouched** demo. It creates records and submits the example review once. See [release verification](docs/DEMO_INSTALLATION.md) for scan scope and limitations.

## Documentation

| Path | Contents |
|---|---|
| [Azure demo](docs/AZURE_DEMO.md) | Hosting topology, security boundaries, operating guidance and [verification results](docs/PHASE10B_DEPLOYMENT_REPORT.md) |
| [backend/](backend/) | Feature modules, migrations and tests. Start with [architecture](docs/ARCHITECTURE.md) and [API contract](docs/API_CONTRACT.md). |
| [frontend/](frontend/) | React routes, features and Nginx configuration |
| [infra/](infra/) | Database and cache builds, isolated demo helpers |
| [docs/](docs/) | [Requirements](docs/SRS.md), [Project Implementation Roadmap](docs/IMPLEMENTATION_ROADMAP.md), [progress](docs/PROGRESS.md) and [guided demonstration](docs/DEMO_GUIDE.md) |
| [.github/workflows/](.github/workflows/) | [Backend and frontend CI](.github/workflows/ci.yml) |

The API prefix is `/api/v1`. Browse `/cars` and `/services`, sign in through `/auth/login`, then use `/me/bookings`, `/vendor/dashboard` or `/admin/dashboard` with the corresponding authorization. [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) is available in manual development only.

## Troubleshooting and FAQ

- **Hosted site unavailable?** Check [API health](https://drivehub-kamalraj.indiasouthcentral.cloudapp.azure.com/api/v1/health). The academic demo runs on a single VM. The local Docker demo works independently.
- **Local startup stalled?** Inspect `ps -a` and backend logs above. Check Linux container mode, Docker memory, registry access and port conflicts on 18080 and 18025. Retry the startup command after correcting the cause.
- **No email?** On Azure, check your inbox and spam folder. Wait for the resend timer before requesting a fresh code. In Docker, open Mailpit on port 18025. Use the newest code. Real SMTP is optional in [manual development](docs/AUTHENTICATION_RECOVERY.md).
- **No new local appointments?** Initial slots span the first 30 days after setup. Publish additional slots from the vendor account. Restarting preserves edits.
- **Why is checkout unavailable?** The local Docker demo deliberately disables checkout. For a simulated payment, use the [hosted demo](#hosted-demo) with an active hold or configure your own Test Mode environment.

## Limitations and contributions

DriveHub is an academic MVP with one service bay per vendor, manual refund review and best-effort email. The single VM has no failover. Capacity under production traffic has not been measured. External webhook delivery, hosted appointment checkout, backup restoration, native ARM operation and independent accessibility remain unverified. See [operational limits](docs/AZURE_DEMO.md#operating-limits-and-recovery).

For a proposed change, describe the use case and reproduction steps, keep migrations additive and include a focused regression test. Never attach secrets, inbox contents or private logs.

**Author and contact** · [Kamal-Raj-A on GitHub](https://github.com/Kamal-Raj-A) · [LinkedIn](https://www.linkedin.com/in/kamal-raj-a-2a5054290/) · [Project issues](https://github.com/Kamal-Raj-A/DriveHub/issues)
