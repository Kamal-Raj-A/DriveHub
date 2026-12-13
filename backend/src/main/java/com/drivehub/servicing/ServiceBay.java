package com.drivehub.servicing;

import com.drivehub.identity.IdentityFailure;
import java.time.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

@Component
@Transactional(propagation=Propagation.MANDATORY)
public class ServiceBay {
    private final JdbcClient db;
    ServiceBay(JdbcClient db) { this.db=db; }

    static IdentityFailure missing() {
        return new IdentityFailure(HttpStatus.NOT_FOUND,"RESOURCE_NOT_FOUND","Service or appointment unavailable.");
    }
    static IdentityFailure busy() {
        return new IdentityFailure(HttpStatus.CONFLICT,"RESOURCE_UNAVAILABLE","This appointment conflicts with another slot or is unavailable.");
    }

    void lock(long vendor) {
        db.sql("SELECT id FROM vendors WHERE id=? FOR UPDATE").param(vendor).query(Long.class).optional().orElseThrow(ServiceBay::missing);
    }

    public record Slot(long vendor, String label, String location, long price, LocalDateTime start, LocalDateTime end, boolean offered) {}

    public Slot lockSlot(long slot) {
        long vendor=db.sql("SELECT vendor_id FROM service_slots WHERE id=?").param(slot)
                .query(Long.class).optional().orElseThrow(ServiceBay::missing);
        lock(vendor);
        return db.sql("SELECT * FROM service_slots WHERE id=? AND vendor_id=? FOR UPDATE").params(slot,vendor)
                .query((r,n)->new Slot(vendor,r.getString("label"),r.getString("location"),r.getLong("price_minor"),
                        r.getObject("starts_at",LocalDateTime.class),r.getObject("ends_at",LocalDateTime.class),r.getBoolean("offered"))).single();
    }

    static final String FROM=" FROM maintenance_services s JOIN vendors v ON v.id=s.vendor_id JOIN users u ON u.id=v.owner_user_id ";
    static final String PUBLIC=" s.active AND v.approval_status='APPROVED' AND u.status='ACTIVE' AND EXISTS(SELECT 1 FROM user_roles ur WHERE ur.user_id=u.id AND ur.role='VENDOR') ";

    public void requireAvailable(long id, Slot slot, LocalDateTime now) {
        if (!slot.offered || slot.start.isBefore(now.plusMinutes(15))) throw busy();
        if (!db.sql("SELECT EXISTS(SELECT 1 "+FROM+" JOIN service_slots a ON a.service_id=s.id WHERE a.id=? AND "+PUBLIC+")")
                .param(id).query(Boolean.class).single()) throw busy();
        // Also guard against overlapping legacy rows with different IDs.
        if (db.sql("""
                SELECT EXISTS(SELECT 1 FROM service_slots a JOIN slot_claims c ON c.slot_id=a.id
                WHERE a.vendor_id=? AND a.starts_at<? AND a.ends_at>?)
                """).params(slot.vendor,slot.end,slot.start).query(Boolean.class).single()) throw busy();
    }
}
