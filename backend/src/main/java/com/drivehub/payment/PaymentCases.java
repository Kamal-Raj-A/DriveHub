package com.drivehub.payment;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

@Component
@Transactional(propagation=Propagation.MANDATORY)
public class PaymentCases {
    private final JdbcTemplate db;
    PaymentCases(JdbcTemplate db) {this.db=db;}
    void open(String key,String reason,String event,Long order,Long payment) {
        db.update("""
                INSERT INTO payment_cases(case_key,reason,event_id,order_id,payment_id,state,created_at)
                VALUES (?,?,?,?,?,'OPEN',UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE id=id
                """,key,reason,event,order,payment);
        if(order!=null && key.startsWith("refund:")) notifyReview(db,db.queryForObject("SELECT id FROM payment_cases WHERE case_key=?",Long.class,key),"opened");
    }
    static void notifyReview(JdbcTemplate db,long id,String state) {
        db.update("""
                INSERT INTO notifications(recipient_user_id,booking_id,event_key,message,destination,created_at)
                SELECT b.customer_id,b.id,CONCAT('review:',c.id,':',?),CONCAT('Payment review ',?,' · Booking #',b.id),
                CONCAT('/me/bookings/',b.id),UTC_TIMESTAMP(6) FROM payment_cases c
                JOIN payment_orders o ON o.id=c.order_id JOIN bookings b ON b.id=o.booking_id
                WHERE c.id=? AND c.reason IN ('PAID_CANCELLATION','LATE_CAPTURE','SECOND_CAPTURE')
                ON DUPLICATE KEY UPDATE event_key=notifications.event_key
                """,state,state,id);
    }
    public boolean requestRefund(long booking) {
        var applied=db.query("""
                SELECT o.id,p.id,p.provider_payment_id FROM payment_orders o JOIN payments p ON p.applied_order_id=o.id
                WHERE o.booking_id=? FOR UPDATE
                """,(rs,n)->new Applied(rs.getLong(1),rs.getLong(2),rs.getString(3)),booking);
        if(applied.isEmpty()) return false;
        var payment=applied.getFirst();
        open("refund:"+payment.provider,"PAID_CANCELLATION",null,payment.order,payment.id);
        return true;
    }
    private record Applied(long order,long id,String provider) {}
}
