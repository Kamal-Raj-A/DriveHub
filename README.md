# DriveHub – Car Rental & Service Booking Platform

DriveHub lets customers rent cars by the day and book vehicle-service appointments with independent vendors. The project review centres on two questions. Can two customers reserve the same inventory? Can a delayed or repeated payment message confirm the wrong booking?

**Phase 2 scaffold verified locally · 11 December 2026.** The repository includes the React landing page, Spring Boot infrastructure and the initial database schema. The progress tracker records local verification.

## The intended customer journey

1. An administrator approves a vendor and its car listing. The vendor publishes prices, blocks maintenance dates and offers service appointments.
2. A customer selects dates or a service slot. The API snapshots the price and holds the inventory for 15 minutes. A rental from 10 to 12 March consumes the 10th and 11th. Another customer can pick up the car on the 12th.
3. The backend creates a Razorpay Test Mode order. Checkout returns the customer to a booking status screen. A verified capture can confirm an eligible hold. An expired hold makes its inventory available to the next customer.
4. Customers can cancel eligible bookings or review completed ones. Vendors see their bookings and earnings. Administrators can trace each payment decision and resolve exceptions.

## Planned stack

| Layer | Choices |
| --- | --- |
| Browser | React, TypeScript, Vite, Tailwind CSS, shadcn/ui, React Router, TanStack Query and Recharts |
| API | Java 21, Spring Boot 3.5.x, Maven Wrapper, Spring Security, JWT, Spring Data JPA, Hibernate, Bean Validation, MapStruct and springdoc OpenAPI/Swagger UI |
| Persistence | MySQL 8.4 with InnoDB, schema changes through Flyway, Redis for caching and rate limiting |
| Integration and delivery | Razorpay Test Mode, Docker Compose, JUnit 5, Mockito, Testcontainers and GitHub Actions CI |

One backend deployment gives a booking, its inventory claims and its payment decision a shared transaction boundary. MySQL holds the durable facts. Redis can restart without losing a reservation. See the transaction and failure examples in the [architecture](docs/ARCHITECTURE.md).

## Project guide

| Document | What to look for |
| --- | --- |
| [Engineering instructions](AGENTS.md) | Rules that apply to future changes |
| [Requirements](docs/SRS.md) | Role permissions, MVP policies and measurable acceptance criteria |
| [Architecture](docs/ARCHITECTURE.md) | Module ownership, lock order, webhook flow and recovery |
| [Database design](docs/DATABASE_DESIGN.md) | Relationships, keys, constraints and query indexes |
| [API contract](docs/API_CONTRACT.md) | Routes, DTOs, error codes and client retry behaviour |
| [Seven-day plan](docs/IMPLEMENTATION_PLAN.md) | Daily demonstrations, dependencies, risks and scope trade-offs |
| [Progress](docs/PROGRESS.md) | Verified tool versions, blockers and phase-by-phase checklist |

## Local development

Use JDK 21, Node 22.12 or later in the 22.x line, and Docker Desktop with Compose. Set the shell session's Java path if an older or newer installation takes precedence. For the verified Windows installation:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
docker compose version
```

From the workspace root, copy `.env.example` to `.env` on first setup. Replace the three development password placeholders with separate private values. Set `MYSQL_PORT=3307` if 3306 cannot be bound. The API and Compose both read the same file.

```powershell
Copy-Item -LiteralPath .env.example -Destination .env
# Edit .env before starting containers.
docker compose up -d --wait
docker compose ps
```

From the root in a second PowerShell window with Java 21 selected:

```powershell
Set-Location backend
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=dev'
```

From the root in a third PowerShell window:

```powershell
Set-Location frontend
npm.cmd ci
npm.cmd run dev
```

- [Frontend](http://127.0.0.1:5173) displays live API status in development.
- [API health](http://127.0.0.1:8080/api/v1/health) and [proxied health](http://127.0.0.1:5173/api/v1/health) include MySQL and Redis via Actuator.
- [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) and [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs) are enabled by the development profile.
- The Vite development server proxies `/api` to the API on port 8080. Shared deployments should route `/api` through the same origin. `VITE_API_BASE_URL` sets the browser API prefix. Use `VITE_API_PROXY_TARGET` to override the local proxy destination.

Run `.\mvnw.cmd -B -ntp verify` from `backend/` with Docker running. From `frontend/`, run `npm.cmd run lint`, `npm.cmd run typecheck` and `npm.cmd run build`. The integration tests start separate MySQL and Redis containers.

Stop Spring Boot and Vite with Ctrl+C in their respective terminals. From the workspace root run `docker compose down`. Named volumes retain local data. MySQL reads its initial account settings when it initializes a new data directory.


Spring Boot 3.5.16 is the final open-source release of the requested 3.5.x line. Use that public patch for the academic MVP. Before an internet-facing production deployment, choose a supported release or arrange supported maintenance. [Spring release announcement](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/)
