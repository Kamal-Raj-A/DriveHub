package com.drivehub.booking;

import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
class RentalJobs {
    private final JdbcClient jdbc;
    private final RentalLifecycle lifecycle;
    RentalJobs(JdbcClient jdbc, RentalLifecycle lifecycle) { this.jdbc = jdbc; this.lifecycle = lifecycle; }

    @Scheduled(fixedDelayString = "${drivehub.booking.sweep-ms:60000}")
    void sweep() {
        sweep("status='PENDING' AND expires_at<=UTC_TIMESTAMP(6)", "expires_at");
        sweep("status='CONFIRMED' AND ends_at<=UTC_TIMESTAMP(6)", "ends_at");
    }

    private void sweep(String due, String deadline) {
        var candidates = jdbc.sql("SELECT id FROM bookings WHERE " + due
                + " ORDER BY " + deadline + ",id LIMIT 100").query(Long.class).list();
        for (var row : candidates) {
            try { lifecycle.settleCandidate(row); }
            catch (org.springframework.dao.TransientDataAccessException e) {
                LoggerFactory.getLogger(RentalJobs.class).warn("Booking sweep will retry booking {}", row);
            }
        }
    }
}
