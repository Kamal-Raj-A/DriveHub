package com.drivehub.payment;

import com.drivehub.booking.RentalLifecycle;
import com.drivehub.identity.*;
import com.drivehub.notification.Delivery;
import java.time.Instant;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
@Transactional(isolation=Isolation.READ_COMMITTED)
class Refunds {
    private final JdbcTemplate db;
    private final RentalLifecycle lifecycle;
    private final PaymentReports reports;
    private final Delivery delivery;
    Refunds(JdbcTemplate db,RentalLifecycle lifecycle,PaymentReports reports,Delivery delivery){
        this.db=db;this.lifecycle=lifecycle;this.reports=reports;this.delivery=delivery;
    }
    record Reason(@NotBlank @Size(max=500) String reason){}
    record Step(@NotNull @Pattern(regexp="APPROVED|REJECTED|REFUNDED") String stage,@NotBlank @Size(max=500) String note){}
    record Item(String id,String bookingId,String payment,long amountMinor,String stage,String reason,String decision,Instant at){}
    record History(String stage,String note,Instant at){}
    private IdentityFailure invalid(){return new IdentityFailure(CONFLICT,"REFUND_STATE","This refund is no longer eligible for this action.");}
    @PostMapping("/me/bookings/{id}/refund") @ResponseStatus(NO_CONTENT)
    void start(@PathVariable long id,@AuthenticationPrincipal CurrentUser user,@Valid @RequestBody Reason body){
        if(db.queryForObject("""
            SELECT COUNT(*) FROM bookings b JOIN payment_orders o ON o.booking_id=b.id JOIN payments p ON p.applied_order_id=o.id
            WHERE b.id=? AND b.customer_id=? AND b.status='CONFIRMED' AND b.starts_at>UTC_TIMESTAMP(6) AND p.captured
            """,Integer.class,id,user.id())!=1)throw invalid();
        lifecycle.cancel(user.id(),id);
        if(db.update("""
            UPDATE payment_cases c JOIN payment_orders o ON o.id=c.order_id
            SET c.customer_reason=?,c.refund_step='REQUESTED'
            WHERE o.booking_id=? AND c.reason='PAID_CANCELLATION' AND c.state='OPEN' AND c.refund_step IS NULL
            """,body.reason,id)!=1)throw invalid();
        db.update("""
            INSERT INTO refund_events(case_id,actor,stage,note)
            SELECT c.id,?,'REQUESTED',? FROM payment_cases c JOIN payment_orders o ON o.id=c.order_id
            WHERE o.booking_id=? AND c.reason='PAID_CANCELLATION'
            """,user.id(),body.reason,id);
    }
    @GetMapping("/{area:admin|me}/refunds")
    List<Item> list(@PathVariable String area,@AuthenticationPrincipal CurrentUser user,@RequestParam(defaultValue="0") @Min(0) int page){
        return db.query("""
            SELECT c.id,b.id,p.provider_payment_id,p.observed_amount_minor,
            CASE WHEN c.refund_confirmed THEN 'REFUNDED' WHEN c.state='RESOLVED' THEN 'REJECTED'
                 ELSE COALESCE(c.refund_step,'REQUESTED') END,c.customer_reason,
            COALESCE(c.resolution,(SELECT note FROM refund_events WHERE case_id=c.id AND stage='APPROVED')),c.created_at
            FROM payment_cases c JOIN payment_orders o ON o.id=c.order_id JOIN payments p ON p.applied_order_id=o.id AND p.id=c.payment_id
            JOIN bookings b ON b.id=o.booking_id WHERE c.reason='PAID_CANCELLATION' AND (? OR b.customer_id=?)
            ORDER BY c.id DESC LIMIT 25 OFFSET ?
            """,(r,n)->new Item(r.getString(1),r.getString(2),r.getString(3),r.getLong(4),r.getString(5),r.getString(6),r.getString(7),r.getTimestamp(8).toInstant()),
            area.equals("admin"),user.id(),25L*page);
    }
    @GetMapping("/admin/refunds/{id}")
    List<History> history(@PathVariable long id){
        return db.query("SELECT stage,note,created FROM refund_events WHERE case_id=? ORDER BY id",
            (r,n)->new History(r.getString(1),r.getString(2),r.getTimestamp(3).toInstant()),id);
    }
    @PutMapping("/admin/refunds/{id}") @ResponseStatus(NO_CONTENT)
    void decide(@PathVariable long id,@AuthenticationPrincipal CurrentUser admin,@Valid @RequestBody Step step){
        var rows=db.queryForList("""
            SELECT c.refund_step,b.customer_id FROM payment_cases c JOIN payment_orders o ON o.id=c.order_id
            JOIN bookings b ON b.id=o.booking_id JOIN payments p ON p.applied_order_id=o.id AND p.id=c.payment_id
            WHERE c.id=? AND c.state='OPEN' AND c.reason='PAID_CANCELLATION' AND p.captured AND b.status='CANCELLED'
            AND p.observed_amount_minor=b.total_minor FOR UPDATE
            """,id);
        if(rows.isEmpty())throw invalid();
        var row=rows.getFirst();
        if("APPROVED".equals(row.get("refund_step"))!=step.stage.equals("REFUNDED"))throw invalid();
        db.update("UPDATE payment_cases SET refund_step=? WHERE id=?",step.stage,id);
        db.update("INSERT INTO refund_events(case_id,actor,stage,note) VALUES(?,?,?,?)",id,admin.id(),step.stage,step.note);
        if(!step.stage.equals("APPROVED"))reports.resolve(id,admin.id(),step.note,"simulation-"+id,step.stage.equals("REFUNDED"));
        delivery.notify(((Number)row.get("customer_id")).longValue(),"simulation:"+id+step.stage,
            "Simulated refund #"+id+" · "+step.stage,"/me/payments");
    }
}
