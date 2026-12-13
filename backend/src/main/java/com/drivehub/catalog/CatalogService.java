package com.drivehub.catalog;

import static com.drivehub.catalog.CatalogModels.*;
import static com.drivehub.catalog.CatalogRepository.*;
import static org.springframework.http.HttpStatus.*;
import com.drivehub.identity.IdentityFailure;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(readOnly=true,isolation=Isolation.READ_COMMITTED)
class CatalogService {
    record Changed() {}
    private final JdbcClient jdbc;
    private final CatalogRepository cars;
    private final ApplicationEventPublisher events;
    private final com.drivehub.booking.RentalLifecycle lifecycle;
    CatalogService(JdbcClient jdbc,CatalogRepository cars,ApplicationEventPublisher events,com.drivehub.booking.RentalLifecycle lifecycle) {
        this.lifecycle=lifecycle;
        this.jdbc=jdbc; this.cars=cars; this.events=events;
    }

    Page<CarView> search(Search search) {
        if (search.startDate()!=null || search.endDate()!=null) range(search.startDate(),search.endDate());
        if (search.minDailyRateMinor()!=null && search.maxDailyRateMinor()!=null
                && search.minDailyRateMinor()>search.maxDailyRateMinor()) throw invalid("Minimum price exceeds maximum price.");
        return cars.search(search);
    }

    Preview preview(long id,LocalDate start,LocalDate end) {
        long days=range(start,end);
        CarView car=cars.publicCar(id);
        var occupied=jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM car_days d LEFT JOIN bookings b ON b.id=d.booking_id
                WHERE d.car_id=:id AND d.rental_date>=:startDate AND d.rental_date<:endDate AND
                """+OCCUPIED+")").param("id",id).param("startDate",start).param("endDate",end).query(Boolean.class).single();
        return new Preview(car.id(),start,end,!occupied,occupied ? null : car.dailyRateMinor()*days,"INR",car.dailyRateMinor(),days);
    }

    List<Day> calendar(long id,long vendor,LocalDate start,LocalDate end) {
        range(start,end);
        cars.owned(id,vendor);
        var statuses=new HashMap<LocalDate,String>();
        jdbc.sql("""
                SELECT d.rental_date, CASE WHEN d.booking_id IS NULL THEN 'BLOCKED' ELSE 'BOOKED' END state
                FROM car_days d LEFT JOIN bookings b ON b.id=d.booking_id
                WHERE d.car_id=:id AND d.rental_date>=:startDate AND d.rental_date<:endDate AND
                """+OCCUPIED).param("id",id).param("startDate",start).param("endDate",end)
                .query((row,n)->new Day(row.getObject("rental_date",LocalDate.class),row.getString("state")))
                .list().forEach(day->statuses.put(day.date(),day.status()));
        return start.datesUntil(end).map(date->new Day(date,statuses.getOrDefault(date,"FREE"))).toList();
    }

    private static final String FIELDS = """
            make=:make, model=:model, model_year=:year, registration_normalized=:registration,
            vehicle_type=:type, fuel=:fuel, transmission=:transmission, seats=:seats, city=:city,
            pickup_location=:location, daily_rate_minor=:price, description=:description, image_urls=:images
            """;
    private Map<String,Object> fields(Input input) {
        var values=new HashMap<String,Object>();
        values.put("make",input.make().strip()); values.put("model",input.model().strip());
        values.put("year",input.year()); values.put("registration",input.registration().replaceAll("[ -]","").toUpperCase(Locale.ROOT));
        values.put("type",input.vehicleType().name()); values.put("fuel",input.fuel().name());
        values.put("transmission",input.transmission().name()); values.put("seats",input.seats());
        values.put("city",input.city().strip()); values.put("location",input.pickupLocation().strip());
        values.put("price",input.dailyPrice().movePointRight(2).longValueExact());
        values.put("description",input.description().strip()); values.put("images",cars.images(input.imageUrls()));
        return values;
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Listing create(long vendor,Input input) {
        var key=new GeneratedKeyHolder();
        try {
            jdbc.sql("INSERT INTO cars SET vendor_id=:vendor, approval_status='PENDING',active=TRUE,"+FIELDS)
                    .params(fields(input)).param("vendor",vendor).update(key,"id");
        } catch (DuplicateKeyException ex) { throw conflict("REGISTRATION_UNAVAILABLE","Registration number is already in use."); }
        changed();
        return cars.listing(Objects.requireNonNull(key.getKey()).longValue());
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Listing edit(long id,long vendor,Input input) {
        lock(id,vendor);
        var old=cars.owned(id,vendor);
        var params=fields(input);
        CarView car=old.car();
        boolean priceOnly=Objects.equals(car.make(),params.get("make")) && Objects.equals(car.model(),params.get("model"))
                && Objects.equals(car.year(),input.year()) && Objects.equals(old.registration(),params.get("registration"))
                && Objects.equals(car.city(),params.get("city")) && Objects.equals(car.pickupLocation(),params.get("location"))
                && Objects.equals(car.description(),params.get("description")) && Objects.equals(car.imageUrls(),input.imageUrls())
                && input.vehicleType().name().equals(car.vehicleType()) && input.fuel().name().equals(car.fuel())
                && input.transmission().name().equals(car.transmission()) && input.seats()==car.seats();
        String decision=priceOnly ? "" : ", approval_status='PENDING',decided_at=NULL,decided_by=NULL,decision_reason=NULL";
        try { jdbc.sql("UPDATE cars SET "+FIELDS+decision+" WHERE id=:id").params(params).param("id",id).update(); }
        catch (DuplicateKeyException ex) { throw conflict("REGISTRATION_UNAVAILABLE","Registration number is already in use."); }
        changed();
        return cars.owned(id,vendor);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Listing decide(long id,long admin,Review review) {
        lock(id,null);
        var listing=cars.listing(id);
        if (listing.approvalStatus().equals(review.decision().name())) return listing;
        if (!listing.active() || !listing.approvalStatus().equals("PENDING"))
            throw conflict("INVALID_STATE","Only active pending listings can be reviewed.");
        jdbc.sql("UPDATE cars SET approval_status=:state,decided_by=:admin,decided_at=UTC_TIMESTAMP(6),decision_reason=:reason WHERE id=:id")
                .param("state",review.decision().name()).param("admin",admin)
                .param("reason",review.reason()==null ? "" : review.reason().strip()).param("id",id).update();
        jdbc.sql("""
                INSERT INTO notifications(recipient_user_id,event_key,message,destination,created_at)
                SELECT v.owner_user_id,UUID(),CONCAT(c.make,' ',c.model,' · ',c.approval_status),'/vendor/fleet',UTC_TIMESTAMP(6)
                FROM cars c JOIN vendors v ON v.id=c.vendor_id WHERE c.id=?
                """).param(id).update();
        changed();
        return cars.listing(id);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Listing reactivate(long id,long vendor) {
        lock(id,vendor);
        var listing=cars.owned(id,vendor);
        if(listing.active()) throw conflict("INVALID_STATE","This listing is already active.");
        jdbc.sql("UPDATE cars SET active=TRUE,approval_status='PENDING',decided_by=NULL,decided_at=NULL,decision_reason=NULL WHERE id=?")
                .param(id).update();
        changed();
        return cars.owned(id,vendor);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void deactivate(long id,Long vendor) {
        lock(id,vendor);
        jdbc.sql("UPDATE cars SET active=FALSE WHERE id=:id").param("id",id).update();
        changed();
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void block(long id,long vendor,Block block) {
        range(block.startDate(),block.endDate());
        lock(id,vendor);
        lifecycle.settleDueForLockedCar(id);
        try {
            for (LocalDate date : block.startDate().datesUntil(block.endDate()).toList()) {
                jdbc.sql("INSERT INTO car_days (car_id,rental_date,block_reason) VALUES (:id,:date,:reason)")
                        .param("id",id).param("date",date).param("reason",block.reason().strip()).update();
            }
        } catch (DuplicateKeyException ex) { throw conflict("RESOURCE_UNAVAILABLE","One or more days already have a block or reservation."); }
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void unblock(long id,long vendor,LocalDate start,LocalDate end) {
        range(start,end);
        lock(id,vendor);
        jdbc.sql("DELETE FROM car_days WHERE car_id=:id AND booking_id IS NULL AND rental_date>=:start AND rental_date<:end")
                .param("id",id).param("start",start).param("end",end).update();
    }

    private void lock(long id,Long vendor) {
        var query=jdbc.sql("SELECT id FROM cars WHERE id=:id"+(vendor==null ? "" : " AND vendor_id=:vendor")+" FOR UPDATE")
                .param("id",id);
        if (vendor!=null) query.param("vendor",vendor);
        query.query(Long.class).optional().orElseThrow(CatalogService::missing);
    }

    private void changed() { events.publishEvent(new Changed()); }
    private static long range(LocalDate start,LocalDate end) {
        long days=start==null || end==null ? 0 : ChronoUnit.DAYS.between(start,end);
        if (days<1 || days>30 || start.getYear()<1000 || end.getYear()>9999)
            throw invalid("Select an exclusive date range of 1–30 days.");
        return days;
    }
    static IdentityFailure missing() { return new IdentityFailure(NOT_FOUND,"RESOURCE_NOT_FOUND","Listing unavailable."); }
    private static IdentityFailure invalid(String detail) { return new IdentityFailure(BAD_REQUEST,"VALIDATION_ERROR",detail); }
    private static IdentityFailure conflict(String code,String detail) { return new IdentityFailure(CONFLICT,code,detail); }
}
