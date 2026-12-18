package com.drivehub.payment;

import com.drivehub.identity.IdentityFailure;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(readOnly=true)
class PaymentReports {
    record Payment(String id,String bookingId,String providerOrderId,String providerPaymentId,long amountMinor,
                   String currency,String status,boolean applied,String kind) {}
    record Review(String id,String bookingId,String reason,String state,String eventId,String providerOrderId,
                  String providerPaymentId,String reference,String resolution) {}
    private final JdbcTemplate db;
    PaymentReports(JdbcTemplate db) {this.db=db;}
    List<Payment> payments(Long customer,Long booking,int page) {
        var args=new ArrayList<Object>();
        String where=" WHERE 1=1";
        if(customer!=null) {where+=" AND b.customer_id=?";args.add(customer);}
        if(booking!=null) {where+=" AND b.id=?";args.add(booking);}
        args.add((long)page*25);
        return db.query("""
                SELECT p.id,b.id,o.provider_order_id,p.provider_payment_id,p.observed_amount_minor,
                       p.observed_currency,p.provider_status,p.applied_order_id IS NOT NULL,b.kind
                FROM payments p JOIN payment_orders o ON o.id=p.order_id JOIN bookings b ON b.id=o.booking_id
                """+where+" ORDER BY p.id DESC LIMIT 25 OFFSET ?",(rs,n)->new Payment(rs.getString(1),rs.getString(2),
                        rs.getString(3),rs.getString(4),rs.getLong(5),rs.getString(6),rs.getString(7),rs.getBoolean(8),rs.getString(9)),args.toArray());
    }
    List<Review> reviews(String state,int page) {
        return db.query("""
                SELECT c.id,o.booking_id,c.reason,c.state,c.event_id,COALESCE(o.provider_order_id,e.provider_order_id),
                    COALESCE(p.provider_payment_id,e.provider_payment_id),c.provider_reference,c.resolution
                FROM payment_cases c LEFT JOIN webhook_inbox e ON e.event_id=c.event_id
                LEFT JOIN payment_orders o ON o.id=c.order_id LEFT JOIN payments p ON p.id=c.payment_id
                WHERE c.state=? ORDER BY c.id DESC LIMIT 25 OFFSET ?
                """,(rs,n)->new Review(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),
                        rs.getString(6),rs.getString(7),rs.getString(8),rs.getString(9)),state,(long)page*25);
    }
    @Transactional
    void retry(long id) {
        var review=db.queryForList("SELECT order_id,event_id,state FROM payment_cases WHERE id=?",id);
        if(review.isEmpty()) throw OrderTransactions.missing();
        var row=review.getFirst();
        if(!"OPEN".equals(row.get("state"))) throw closed();
        if(row.get("order_id")!=null)
            db.update("UPDATE payment_orders SET next_check_at=UTC_TIMESTAMP(6),check_count=0 WHERE id=?",row.get("order_id"));
        if(row.get("event_id")!=null)
            db.update("UPDATE webhook_inbox SET state='DEFERRED',next_attempt_at=UTC_TIMESTAMP(6),retry_count=0 WHERE event_id=? AND state IN ('REVIEW','DEFERRED')",
                    row.get("event_id"));
    }
    @Transactional
    void resolve(long id,long admin,String note,String reference,boolean refundConfirmed) {
        var rows=db.queryForList("SELECT refund_step,state,resolution,provider_reference,reason,refund_confirmed+0 AS refunded FROM payment_cases WHERE id=? FOR UPDATE",id);
        if(rows.isEmpty()) throw OrderTransactions.missing();
        var row=rows.getFirst();
        if("RESOLVED".equals(row.get("state"))) {
            if(refundConfirmed==(((Number)row.get("refunded")).intValue()==1) && note.equals(row.get("resolution")) && reference.equals(row.get("provider_reference"))) return;
            throw closed();
        }
        if(java.util.Set.of("REQUESTED","APPROVED").contains(String.valueOf(row.get("refund_step")))) throw closed();
        if(refundConfirmed && !"PAID_CANCELLATION".equals(row.get("reason")))
            throw new IdentityFailure(HttpStatus.BAD_REQUEST,"INVALID_CASE","Only applied cancellation refunds count against booking revenue.");
        db.update("""
                UPDATE payment_cases SET state='RESOLVED',resolved_by=?,resolved_at=UTC_TIMESTAMP(6),
                    resolution=?,provider_reference=?,refund_confirmed=? WHERE id=?
                """,admin,note,reference,refundConfirmed,id);
        PaymentCases.notifyReview(db,id,"resolved");
    }
    private static IdentityFailure closed() { return new IdentityFailure(HttpStatus.CONFLICT,"CASE_CLOSED","This review is already closed."); }
}
