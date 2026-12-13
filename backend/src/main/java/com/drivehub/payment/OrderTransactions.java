package com.drivehub.payment;

import com.drivehub.booking.RentalLifecycle;
import com.drivehub.identity.IdentityFailure;
import java.time.*;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
class OrderTransactions {
    record Local(long id,long booking,String receipt,String provider,long amount,String currency,String state) {}
    record Intent(Local order,boolean creator,Instant expires) {}
    private final JdbcTemplate db;
    private final RentalLifecycle rentals;
    private final PaymentCases cases;
    OrderTransactions(JdbcTemplate db,RentalLifecycle rentals,PaymentCases cases) {this.db=db;this.rentals=rentals;this.cases=cases;}

    private Local lookup(long booking,boolean lock) {
        return db.query("SELECT id,booking_id,receipt,provider_order_id,expected_amount_minor,currency,state FROM payment_orders WHERE booking_id=?"
                +(lock?" FOR UPDATE":""),(rs,n)->new Local(rs.getLong(1),rs.getLong(2),rs.getString(3),rs.getString(4),
                rs.getLong(5),rs.getString(6),rs.getString(7)),booking).stream().findFirst().orElse(null);
    }

    private void owner(long user,long booking) {
        if(!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM bookings WHERE id=? AND customer_id=? AND kind='RENTAL')",
                Boolean.class,booking,user))) throw missing();
    }
    Local ownedOrder(long user,long booking) {
        owner(user,booking);
        var order=lookup(booking,false);
        if(order==null || order.provider==null) throw missing();
        return order;
    }
    static IdentityFailure missing() {return new IdentityFailure(HttpStatus.NOT_FOUND,"RESOURCE_NOT_FOUND","Payment or booking unavailable.");}
    Intent prepare(long user,long booking) {
        owner(user,booking);
        var rental=rentals.lockForCapture(booking);
        if(!rental.status().equals("PENDING") || !rental.hasAllClaims()) return null;
        var order=lookup(booking,true);
        boolean create=order==null;
        if(create) {
            String receipt="dh_"+UUID.randomUUID().toString().replace("-","");
            db.update("""
                    INSERT INTO payment_orders(booking_id,receipt,expected_amount_minor,currency,state,created_at,updated_at,next_check_at)
                    VALUES (?,?,?,?,'CREATING',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)+INTERVAL 1 MINUTE)
                    """,booking,receipt,rental.totalMinor(),rental.currency());
            order=lookup(booking,true);
        }
        return new Intent(order,create,rental.deadlineUtc().toInstant(ZoneOffset.UTC));
    }
    Local get(long booking) {return lookup(booking,false);}
    void attach(long booking,PaymentGateway.Order remote) {
        rentals.lockForCapture(booking);
        var local=lookup(booking,true);
        if(local.receipt.equals(remote.receipt()) && local.amount==remote.amount() && local.currency.equals(remote.currency())
                && remote.id()!=null && remote.id().matches("order_[A-Za-z0-9]{1,74}")
                && (local.provider==null || local.provider.equals(remote.id()))) {
            db.update("""
                    UPDATE payment_orders SET state='READY',provider_order_id=?,updated_at=UTC_TIMESTAMP(6),
                    next_check_at=UTC_TIMESTAMP(6)+INTERVAL 30 SECOND WHERE id=?
                    """,remote.id(),local.id);
            db.update("""
                    UPDATE payment_cases SET state='RESOLVED',resolved_at=UTC_TIMESTAMP(6),resolution='Matched provider receipt'
                    WHERE case_key=? AND state='OPEN'
                    ""","order:"+local.id);
        } else markUncertain(local,"ORDER_TERMS_MISMATCH");
    }
    void recordExhaustedLookup(long booking) {
        var order=lookup(booking,true);
        if(Boolean.TRUE.equals(db.queryForObject("SELECT next_check_at IS NULL FROM payment_orders WHERE id=?",Boolean.class,order.id)))
            cases.open("poll:"+order.id,"PROVIDER_LOOKUP_EXHAUSTED",null,order.id,null);
    }

    void mismatch(long booking,String paymentId) {
        var order=lookup(booking,false);
        cases.open("association:"+paymentId+":"+order.id,"PROVIDER_LOOKUP_MISMATCH",null,order.id,null);
    }
    void uncertain(long booking,String reason) {
        rentals.lockForCapture(booking);
        var order=lookup(booking,true);
        if(order.provider==null) markUncertain(order,reason);
    }
    private void markUncertain(Local order,String reason) {
        db.update("UPDATE payment_orders SET state='RECONCILE',updated_at=UTC_TIMESTAMP(6) WHERE id=?",order.id);
        cases.open("order:"+order.id,reason,null,order.id,null);
    }
}
