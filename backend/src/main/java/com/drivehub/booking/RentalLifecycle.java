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
    RentalLifecycle(JdbcClient jdbc, BookingQueries queries, Clock clock) {
        this.jdbc = jdbc;
        this.queries = queries;
        this.clock = clock;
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
        recordTransition(id);
    }

    void recordTransition(long bookingId) {
        jdbc.sql("""
                INSERT INTO notifications(recipient_user_id,booking_id,booking_status,created_at)
                SELECT customer_id,id,status,updated_at FROM bookings WHERE id=?
                """).param(bookingId).update();
    }

    // Phase 6 must verify the provider event and apply the financial effect in the caller's transaction.
    public record LockedRental(long bookingId, long carId, String status, long totalMinor, String currency,
                               LocalDateTime deadlineUtc, boolean hasAllClaims) {}
    @Transactional(propagation = Propagation.MANDATORY)
    public LockedRental lockForCapture(long id) {
        long car = jdbc.sql("SELECT car_id FROM bookings WHERE id=? AND kind='RENTAL'").param(id)
                .query(Long.class).optional().orElseThrow(Bookings::missing);
        lockCar(car);
        settleLockedBooking(id);
        var dates = jdbc.sql("SELECT rental_date FROM car_days WHERE booking_id=? ORDER BY rental_date FOR UPDATE")
                .param(id).query(LocalDate.class).list();
        return jdbc.sql("""
                SELECT status,total_minor,currency,expires_at,start_date,end_date FROM bookings WHERE id=? FOR UPDATE
                """).param(id).query((rs,n) -> {
                    var start = rs.getObject("start_date", LocalDate.class);
                    var end = rs.getObject("end_date", LocalDate.class);
                    return new LockedRental(id, car, rs.getString("status"), rs.getLong("total_minor"),
                            rs.getString("currency"), rs.getObject("expires_at", LocalDateTime.class),
                            dates.equals(start.datesUntil(end).toList()));
                }).single();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    void settleCandidate(long car, long id) {
        lockCar(car);
        settleLockedBooking(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public View cancel(long customer, long id) {
        var access = new BookingQueries.Access(BookingQueries.Scope.CUSTOMER, customer);
        var original = queries.detail(access, id);
        lockCar(Long.parseLong(original.carId()));
        if (settleLockedBooking(id) == Status.PENDING) {
            release(id, Status.CANCELLED);
        }
        return queries.detail(access,id);
    }
}
