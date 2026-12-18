# Custom workshop requests

Select **Explore Services → OTHER**. Catalog entries remain available. Select a city and approved workshop, identify the vehicle, choose a preferred date and describe the work in 10–1,500 characters. Submission creates a UUID reference, notifies the workshop and starts no hold. Retrying the same reference and payload is safe.

```mermaid
stateDiagram-v2
    REQUESTED --> UNDER_REVIEW
    REQUESTED --> QUOTED
    UNDER_REVIEW --> QUOTED
    REQUESTED --> REJECTED
    UNDER_REVIEW --> REJECTED
    REQUESTED --> CANCELLED
    UNDER_REVIEW --> CANCELLED
    QUOTED --> CANCELLED
    QUOTED --> DECLINED
    QUOTED --> EXPIRED
    QUOTED --> ACCEPTED
    ACCEPTED --> BOOKED
    ACCEPTED --> EXPIRED
    ACCEPTED --> CANCELLED
```

- **Vendor → Service requests** shows assigned work. Start review, reject with a reason or quote directly. Enter service details, duration, labour and parts, one to six existing workshop slots and a future expiry. The server sums paise. A revised quotation supersedes the old version and triggers a new notification.
- **Customer → My requests** shows the latest offer. Decline, cancel before acceptance or choose a time. Options remain shared until accepted. Refresh on a conflict. A retry after acceptance returns the linked booking. The accepted price and terms are fixed.
- Acceptance takes the request lock and uses the normal service reservation transaction. Eligibility, offer revision, expiry, slot duration and availability are rechecked. The unique claim prevents a catalog appointment and a quote using the same slot. The resulting pending booking has 15 minutes for Test Mode payment.
- The request stores ACCEPTED and the booking reference. The read model projects BOOKED for confirmed or completed work and reflects cancellation or expiry. An expired hold releases the slot. Submit a new request to try again. A late capture enters payment reconciliation.
- **Administrator → Service requests** supports workshop and status filters, event history and booking inspection. Inspect related payment records in the payments view. Quote expiry and linked booking outcomes are derived when reading. The audit records explicit decisions.

See the [contract](API_CONTRACT.md#account-security-workshops-and-aftercare) and [local results](PHASE10A2_TEST_REPORT.md).
