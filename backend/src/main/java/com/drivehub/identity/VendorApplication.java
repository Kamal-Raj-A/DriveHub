package com.drivehub.identity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "vendors")
class VendorApplication {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
    long ownerUserId;
    String businessName;
    String city;
    String approvalStatus;
    Long decidedBy;
    Instant decidedAt;
    String decisionReason;
}
