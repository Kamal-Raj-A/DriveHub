package com.drivehub.payment;

import com.drivehub.booking.RentalLifecycle;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
class CaptureLedger {
    private final JdbcTemplate db;
    private final RentalLifecycle rentals;
    private final PaymentCases cases;
    CaptureLedger(JdbcTemplate db,RentalLifecycle rentals,PaymentCases cases) {this.db=db;this.rentals=rentals;this.cases=cases;}
    private record Order(long id,long booking,long amount,String currency) {}
    private record Payment(long id,long order,boolean applied,boolean captured) {}

    String observe(PaymentGateway.Evidence e,String event,String type) {
        var found=db.query("SELECT id,booking_id,expected_amount_minor,currency FROM payment_orders WHERE provider_order_id=?",
                (rs,n)->new Order(rs.getLong(1),rs.getLong(2),rs.getLong(3),rs.getString(4)),e.order());
        if(found.isEmpty()) {
            if(event!=null) cases.open("unmatched:"+event,"UNKNOWN_PROVIDER_ORDER",event,null,null);
            return "DEFERRED";
        }
        var order=found.getFirst();
        var rental=rentals.lockForCapture(order.booking);
        db.queryForObject("SELECT id FROM payment_orders WHERE id=? FOR UPDATE",Long.class,order.id);
        db.update("""
                INSERT INTO payments(order_id,provider_payment_id,observed_amount_minor,observed_currency,provider_status,captured,observed_at)
                VALUES (?,?,?,?,?,?,UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE id=id
                """,order.id,e.id(),e.amount(),e.currency(),e.status(),e.captured());
        var payment=db.queryForObject("SELECT id,order_id,applied_order_id IS NOT NULL,captured FROM payments WHERE provider_payment_id=? FOR UPDATE",
                (rs,n)->new Payment(rs.getLong(1),rs.getLong(2),rs.getBoolean(3),rs.getBoolean(4)),e.id());
        if(payment.order!=order.id) {
            cases.open("association:"+e.id()+":"+order.id,"PAYMENT_ORDER_MISMATCH",event,order.id,payment.id);
            return "REVIEW";
        }
        boolean capture=e.status().equals("captured") && e.captured();
        if(type.equals("payment.captured") && !capture || type.equals("payment.failed") && (e.captured() || !e.status().equals("failed"))) {
            cases.open("evidence:"+e.id(),"INCONSISTENT_CAPTURE_EVIDENCE",event,order.id,payment.id);
            return "REVIEW";
        }
        if(!payment.captured || capture && !payment.applied) {
            db.update("UPDATE payments SET observed_amount_minor=?,observed_currency=?,provider_status=?,captured=?,observed_at=UTC_TIMESTAMP(6) WHERE id=?",
                    e.amount(),e.currency(),e.status(),e.captured(),payment.id);
        }
        if(!capture) return "IGNORED";
        if(e.amount()!=order.amount || e.amount()!=rental.totalMinor() || !e.currency().equals(order.currency) || !e.currency().equals(rental.currency())) {
            cases.open("terms:"+e.id(),"AMOUNT_OR_CURRENCY_MISMATCH",event,order.id,payment.id);
            return "REVIEW";
        }
        if(payment.applied) return "PROCESSED";
        if(rental.status().equals("PENDING") && rental.hasAllClaims() && rentals.confirmBeforeDeadline(order.booking)) {
            db.update("UPDATE payments SET applied_order_id=? WHERE id=?",order.id,payment.id);
            return "PROCESSED";
        }
        String reason=switch(rental.status()) {
            case "CONFIRMED","COMPLETED" -> "SECOND_CAPTURE";
            case "PENDING" -> rental.hasAllClaims() ? "LATE_CAPTURE" : "CLAIMS_MISSING";
            default -> "LATE_CAPTURE";
        };
        cases.open("refund:"+e.id(),reason,event,order.id,payment.id);
        return "REVIEW";
    }
}
