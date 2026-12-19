package com.drivehub.booking;

import static com.drivehub.booking.Bookings.*;
import java.time.*;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class RentalLifecycle {
    private final JdbcClient jdbc;
    private final BookingQueries queries;
    private final Clock clock;
    private final com.drivehub.servicing.ServiceBay bay;
    private final com.drivehub.payment.PaymentCases paymentCases;
    private final com.drivehub.notification.Delivery delivery;
    RentalLifecycle(com.drivehub.notification.Delivery delivery, JdbcClient jdbc, BookingQueries queries, Clock clock, com.drivehub.payment.PaymentCases paymentCases, com.drivehub.servicing.ServiceBay bay) {
        this.delivery=delivery;
        this.bay=bay;
        this.jdbc = jdbc;
        this.queries = queries;
        this.clock = clock;
        this.paymentCases = paymentCases;
    }

    void lockCar(long car) {
        jdbc.sql("SELECT id FROM cars WHERE id=? FOR UPDATE").param(car).query(Long.class)
                .optional().orElseThrow(Bookings::missing);
    }

    LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    // Caller owns the car row. Candidate discovery takes no booking locks.
    @Transactional(propagation = Propagation.MANDATORY)
    public void settleDueForLockedCar(long car) {
        List<Long> due = jdbc.sql("""
                SELECT id FROM bookings WHERE car_id=? AND
                    ((status='PENDING' AND expires_at<=UTC_TIMESTAMP(6)) OR
                     (status='CONFIRMED' AND ends_at<=UTC_TIMESTAMP(6))) ORDER BY id
                """).param(car).query(Long.class).list();
        for (long id : due) settleLockedBooking(id);
    }

    void settleSlot(long slot) {
        jdbc.sql("SELECT booking_id FROM slot_claims WHERE slot_id=?").param(slot).query(Long.class)
                .optional().ifPresent(this::settleLockedBooking);
    }

    private boolean lockInventory(long id) {
        var target=jdbc.sql("SELECT car_id,slot_id FROM bookings WHERE id=?").param(id)
                .query((r,n)->new long[]{r.getLong(1),r.getLong(2)}).optional().orElseThrow(Bookings::missing);
        if(target[1]!=0) bay.lockSlot(target[1]);
        else lockCar(target[0]);
        return target[1]!=0;
    }

    private Status settleLockedBooking(long id) {
        var row = jdbc.sql("SELECT status,expires_at,ends_at FROM bookings WHERE id=? FOR UPDATE").param(id)
                .query((rs,n) -> new Deadline(Status.valueOf(rs.getString(1)), rs.getObject(2,LocalDateTime.class),
                        rs.getObject(3,LocalDateTime.class))).single();
        var now = now();
        Status state = row.status;
        if (state == Status.PENDING && !now.isBefore(row.expires)) state = Status.EXPIRED;
        if (state == Status.CONFIRMED && !now.isBefore(row.end)) state = Status.COMPLETED;
        if (state != row.status) release(id, state);
        return state;
    }
    private record Deadline(Status status, LocalDateTime expires, LocalDateTime end) {}

    void release(long id, Status state) {
        jdbc.sql("UPDATE bookings SET status=?,updated_at=UTC_TIMESTAMP(6) WHERE id=?").params(state.name(), id).update();
        jdbc.sql("DELETE FROM car_days WHERE booking_id=?").param(id).update();
        jdbc.sql("DELETE FROM slot_claims WHERE booking_id=?").param(id).update();
        recordTransition(id);
        if(state==Status.CANCELLED) delivery.booking(id,false);
    }

    void recordTransition(long bookingId) {
        jdbc.sql("""
                INSERT INTO notifications(recipient_user_id,booking_id,booking_status,created_at)
                SELECT customer_id,id,status,updated_at FROM bookings WHERE id=?
                """).param(bookingId).update();
    }

    // Both capture paths verify evidence and apply the financial effect inside this transaction.
    public record LockedBooking(long bookingId, String status, long totalMinor, String currency,
                               LocalDateTime deadlineUtc, boolean hasAllClaims) {}
    @Transactional(propagation = Propagation.MANDATORY)
    public LockedBooking lockForCapture(long id) {
        boolean service=lockInventory(id);
        settleLockedBooking(id);
        boolean claimed=service && jdbc.sql("SELECT slot_id FROM slot_claims WHERE booking_id=? FOR UPDATE")
                .param(id).query(Long.class).optional().isPresent();
        var dates = service ? List.<LocalDate>of() : jdbc.sql("SELECT rental_date FROM car_days WHERE booking_id=? ORDER BY rental_date FOR UPDATE")
                .param(id).query(LocalDate.class).list();
        return jdbc.sql("""
                SELECT status,total_minor,currency,expires_at,start_date,end_date FROM bookings WHERE id=? FOR UPDATE
                """).param(id).query((rs,n) -> {
                    var start = rs.getObject("start_date", LocalDate.class);
                    var end = rs.getObject("end_date", LocalDate.class);
                    return new LockedBooking(id, rs.getString("status"), rs.getLong("total_minor"),
                            rs.getString("currency"), rs.getObject("expires_at", LocalDateTime.class),
                            service ? claimed : dates.equals(start.datesUntil(end).toList()));
                }).single();
    }

    // Caller holds the inventory, booking and financial locks and has validated provider capture evidence.
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean confirmBeforeDeadline(long id) {
        int updated=jdbc.sql("""
                UPDATE bookings SET status='CONFIRMED',updated_at=UTC_TIMESTAMP(6)
                WHERE id=? AND status='PENDING' AND expires_at>UTC_TIMESTAMP(6)
                """).param(id).update();
        if(updated==1) {
            recordTransition(id);
            delivery.booking(id,true);
            jdbc.sql("""
                INSERT INTO notifications(recipient_user_id,event_key,message,destination,created_at)
                SELECT v.owner_user_id,CONCAT('custom:',q.ref),CONCAT('Custom appointment confirmed · #',q.booking_id),
                       CONCAT('/vendor/bookings/',q.booking_id),UTC_TIMESTAMP(6)
                FROM service_requests q JOIN vendors v ON v.id=q.vendor_id WHERE q.booking_id=?
                """).param(id).update();
        }
        else settleLockedBooking(id);
        return updated==1;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    void settleCandidate(long id) {
        lockInventory(id);
        settleLockedBooking(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public View complete(long vendor,long id) {
        var access=new BookingQueries.Access(BookingQueries.Scope.VENDOR,vendor);
        if(queries.detail(access,id).slotId()==null) throw missing();
        lockInventory(id);
        if(settleLockedBooking(id)!=Status.COMPLETED)
            throw new com.drivehub.identity.IdentityFailure(org.springframework.http.HttpStatus.CONFLICT,"INVALID_STATE",
                    "Only confirmed appointments can be completed after their end time.");
        return queries.detail(access,id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public View cancel(long customer, long id) {
        var access = new BookingQueries.Access(BookingQueries.Scope.CUSTOMER, customer);
        queries.detail(access, id);
        lockInventory(id);
        Status state=settleLockedBooking(id);
        boolean beforeStart=state==Status.CONFIRMED && jdbc.sql("SELECT starts_at>UTC_TIMESTAMP(6) FROM bookings WHERE id=?")
                .param(id).query(Boolean.class).single();
        if (state==Status.PENDING || beforeStart && paymentCases.requestRefund(id)) {
            release(id, Status.CANCELLED);
        }
        return queries.detail(access,id);
    }
}
