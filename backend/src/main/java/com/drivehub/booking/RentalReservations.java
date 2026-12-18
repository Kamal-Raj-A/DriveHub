package com.drivehub.booking;

import static com.drivehub.booking.Bookings.*;
import com.drivehub.catalog.RentalTerms;
import com.drivehub.identity.IdentityFailure;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.dao.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class RentalReservations {
    private final JdbcClient jdbc;
    private final BookingQueries queries;
    private final RentalLifecycle lifecycle;
    private final RentalTerms terms;
    private final com.drivehub.servicing.ServiceBay bay;
    private final TransactionTemplate transaction;
    private static final ZoneId RENTAL_ZONE = ZoneId.of("Asia/Kolkata");

    RentalReservations(JdbcClient jdbc, BookingQueries queries, RentalLifecycle lifecycle, RentalTerms terms,
                       PlatformTransactionManager transactions, com.drivehub.servicing.ServiceBay bay) {
        this.jdbc = jdbc;
        this.queries = queries;
        this.lifecycle = lifecycle;
        this.terms = terms;
        this.bay = bay;
        this.transaction = new TransactionTemplate(transactions);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    Result create(long customer, String key, Rental rental) {
        return attempt(customer,key,"RENTAL|" + rental.carId() + "|" + rental.startDate() + "|" + rental.endDate(),
                hash -> reserve(customer,key,hash,rental));
    }

    Result appointment(long customer,String key,long slot) {
        return attempt(customer,key,"SERVICE|"+slot, hash -> {
            var existing=replay(customer,key,hash);
            if(existing!=null) return existing;
            var agreed=bay.lockSlot(slot);
            existing=replay(customer,key,hash);
            if(existing!=null) return existing;
            return claimAppointment(customer,key,slot,hash,agreed);
        });
    }

    // The caller owns the request lock and the outer transaction.
    long quotedAppointment(long customer,String ref,long slot,long vendor) {
        var agreed=bay.lockSlot(slot);
        if(agreed.vendor()!=vendor)throw unavailable();
        var terms=jdbc.sql("""
            SELECT service,labour+parts FROM service_requests r JOIN quote_options o ON o.ref=r.ref AND o.revision=r.revision
            WHERE r.ref=? AND o.slot_id=? AND r.state='QUOTED' AND r.expires>UTC_TIMESTAMP(6)
            """).params(ref,slot).query((rs,n)->new com.drivehub.servicing.ServiceBay.Slot(vendor,rs.getString(1),
                agreed.location(),rs.getLong(2),agreed.start(),agreed.end(),agreed.offered())).optional().orElseThrow(Bookings::unavailable);
        return Long.parseLong(claimAppointment(customer,"quote:"+ref,slot,digest("quote:"+ref+":"+slot),terms).booking().id());
    }

    private Result claimAppointment(long customer,String key,long slot,byte[] hash,com.drivehub.servicing.ServiceBay.Slot agreed){
        lifecycle.settleSlot(slot);
        var now=lifecycle.now();
        bay.requireAvailable(slot,agreed,now);
        var generated=new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO bookings(customer_id,vendor_id,kind,slot_id,starts_at,ends_at,status,created_at,expires_at,
                    updated_at,unit_price_minor,quantity,total_minor,currency,request_key,request_hash,service_label,pickup_label)
                VALUES (?,?,'SERVICE',?,?,?,'PENDING',?,?,?,?,1,?,'INR',?,?,?,?)
                """).params(customer,agreed.vendor(),slot,agreed.start(),agreed.end(),now,now.plusMinutes(15),now,
                        agreed.price(),agreed.price(),key,hash,agreed.label(),agreed.location()).update(generated,"id");
        long id=Objects.requireNonNull(generated.getKey()).longValue();
        try {
            jdbc.sql("INSERT INTO slot_claims(slot_id,booking_id) VALUES (?,?)").params(slot,id).update();
        } catch(DuplicateKeyException e) { throw unavailable(); }
        lifecycle.recordTransition(id);
        return new Result(queries.detail(new BookingQueries.Access(BookingQueries.Scope.CUSTOMER,customer),id),true);

    }

    private Result attempt(long customer,String key,String normalized,java.util.function.Function<byte[],Result> operation) {
        if (!key.matches("[!-~]{1,64}")) throw invalid("Use a printable idempotency key of 1–64 characters.");
        byte[] hash=digest(normalized);
        for (int attempt = 1; ; attempt++) {
            try {
                return transaction.execute(tx -> operation.apply(hash));
            } catch (DuplicateKeyException e) {
                // Only the booking insert can reach here. Resolve a racing request after its transaction committed.
                var winner = transaction.execute(tx -> replay(customer,key,hash));
                if (winner != null) return winner;
                throw e;
            } catch (PessimisticLockingFailureException e) {
                if (attempt >= 3) throw e;
                try { Thread.sleep(ThreadLocalRandom.current().nextLong(5, 30)); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw e; }
            }
        }
    }

    private Result reserve(long customer, String key, byte[] hash, Rental rental) {
        Result existing = replay(customer,key,hash);
        if (existing != null) return existing;
        long car = rental.carId();
        lifecycle.lockCar(car);
        existing = replay(customer,key,hash);
        if (existing != null) return existing;
        var agreed = terms.forApprovedCar(car);
        lifecycle.settleDueForLockedCar(car);
        var now = lifecycle.now();
        long days = ChronoUnit.DAYS.between(rental.startDate(), rental.endDate());
        if (days < 1 || days > 30 || rental.startDate().getYear()<1000 || rental.endDate().getYear()>9999)
            throw invalid("Choose a rental of 1–30 days with an exclusive return date.");
        var start = midnightUtc(rental.startDate());
        if (start.isBefore(now.plusMinutes(15))) throw invalid("Pickup must be at least 15 minutes in the future.");
        if (jdbc.sql("SELECT EXISTS(SELECT 1 FROM car_days WHERE car_id=? AND rental_date>=? AND rental_date<?)")
                .params(car,rental.startDate(),rental.endDate()).query(Boolean.class).single()) throw unavailable();
        long total = BigDecimal.valueOf(agreed.dailyRateMinor()).multiply(BigDecimal.valueOf(days)).longValueExact();
        var generated = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO bookings (customer_id,vendor_id,kind,car_id,start_date,end_date,starts_at,ends_at,
                    status,created_at,expires_at,updated_at,unit_price_minor,quantity,total_minor,currency,
                    request_key,request_hash,vehicle_label,pickup_label)
                VALUES (?,?,'RENTAL',?,?,?,?,?,'PENDING',?,?,?,?,?,?,'INR',?,?,?,?)
                """).params(customer,agreed.vendorId(),car,rental.startDate(),rental.endDate(),start,midnightUtc(rental.endDate()),
                        now,now.plusMinutes(15),now,agreed.dailyRateMinor(),days,total,key,hash,agreed.vehicle(),agreed.pickup())
                .update(generated,"id");
        long id = Objects.requireNonNull(generated.getKey()).longValue();
        try {
            for (LocalDate date = rental.startDate(); date.isBefore(rental.endDate()); date = date.plusDays(1))
                jdbc.sql("INSERT INTO car_days(car_id,rental_date,booking_id) VALUES (?,?,?)").params(car,date,id).update();
        } catch (DuplicateKeyException e) { throw unavailable(); }
        lifecycle.recordTransition(id);
        return new Result(queries.detail(new BookingQueries.Access(BookingQueries.Scope.CUSTOMER,customer),id),true);
    }

    private Result replay(long customer, String key, byte[] hash) {
        return jdbc.sql("SELECT id,request_hash FROM bookings WHERE customer_id=? AND request_key=?")
                .params(customer,key).query((rs,n) -> new Stored(rs.getLong(1),rs.getBytes(2))).optional()
                .map(row -> {
                    if (!MessageDigest.isEqual(hash,row.hash)) throw new IdentityFailure(HttpStatus.CONFLICT,
                            "IDEMPOTENCY_KEY_REUSED","This idempotency key belongs to another booking request.");
                    return new Result(queries.detail(new BookingQueries.Access(BookingQueries.Scope.CUSTOMER, customer),
                            row.id),false);
                }).orElse(null);
    }
    private record Stored(long id, byte[] hash) {}
    private static LocalDateTime midnightUtc(LocalDate day) {
        return LocalDateTime.ofInstant(day.atStartOfDay(RENTAL_ZONE).toInstant(),ZoneOffset.UTC);
    }
    private static byte[] digest(String normalized) {
        try { return MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.US_ASCII)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
