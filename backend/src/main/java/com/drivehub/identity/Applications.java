package com.drivehub.identity;

import java.util.Optional;
import java.util.List;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;

interface Applications extends JpaRepository<VendorApplication, Long> {
    Optional<VendorApplication> findByOwnerUserId(long userId);
    List<VendorApplication> findTop100ByApprovalStatusOrderByIdAsc(String status);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<VendorApplication> findLockedById(long id);
}
