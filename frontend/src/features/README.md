# Frontend feature boundaries

The route table in [main.tsx](../main.tsx) groups customer, vendor and administrator pages behind role checks. The API independently enforces permissions and record ownership.

- **auth** owns in-memory sessions, account pages, dashboard queries and the shared API client.
- **catalog**, **booking** and **servicing** handle fleet management, date quotes, reservations and appointment schedules.
- **payment** opens Razorpay Test Mode Checkout and refreshes server-verified payment state.
- **community** provides the notification inbox and moderated reviews. **home** and **status** provide discovery and development health feedback.

Shared components live in [components](../components). See the [API contract](../../../docs/API_CONTRACT.md) for request formats and retry semantics.
