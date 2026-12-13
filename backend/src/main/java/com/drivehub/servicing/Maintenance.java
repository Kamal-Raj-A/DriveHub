package com.drivehub.servicing;

import static com.drivehub.servicing.ServiceBay.*;
import com.drivehub.identity.IdentityFailure;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
class Maintenance {
    enum Category { GENERAL, OIL_CHANGE, CAR_WASH, TYRES, BATTERY, INSPECTION, OTHER }
    record Input(@NotBlank @Size(max=150) String name, @NotNull Category category,
                 @NotBlank @Size(max=1500) String description, @NotBlank @Size(max=200) String location,
                 @Min(5) @Max(480) int durationMinutes, @Min(100) @Max(100000000) long priceMinor,
                 @NotNull Boolean active) {}
    record Item(String id,String vendor,String city,String name,String category,String description,
                String location,int durationMinutes,long priceMinor,boolean active) {}
    record Appointment(String id,String serviceId,String label,String location,Instant startsAt,Instant endsAt,
                       long priceMinor,boolean offered,boolean reserved) {}
    record Page<T>(List<T> items,int page,int size,long totalElements) {}
    private final JdbcClient db;
    private final ServiceBay bay;
    Maintenance(JdbcClient db,ServiceBay bay) {this.db=db;this.bay=bay;}

    private static final String SELECT="SELECT s.*,v.business_name,v.city"+FROM;
    private static final org.springframework.jdbc.core.RowMapper<Item> ITEM=(r,n)->new Item(r.getString("id"),
            r.getString("business_name"),r.getString("city"),r.getString("name"),r.getString("category"),
            r.getString("description"),r.getString("location"),r.getInt("duration_minutes"),r.getLong("price_minor"),r.getBoolean("active"));

    @Transactional(readOnly=true)
    Page<Item> list(Long owner,boolean visible,String city,Category category,int page,int size) {
        String where=" WHERE "+(visible?PUBLIC:"1=1");
        var args=new HashMap<String,Object>();
        if(owner!=null){where+=" AND s.vendor_id=:vendor";args.put("vendor",owner);}
        if(city!=null && !city.isBlank()){where+=" AND v.city=:city";args.put("city",city.strip());}
        if(category!=null){where+=" AND s.category=:category";args.put("category",category.name());}
        long count=db.sql("SELECT COUNT(*)"+FROM+where).params(args).query(Long.class).single();
        var items=db.sql(SELECT+where+" ORDER BY s.id DESC LIMIT :size OFFSET :offset").params(args)
                .param("size",size).param("offset",(long)size*page).query(ITEM).list();
        return new Page<>(items,page,size,count);
    }

    @Transactional(readOnly=true)
    Item get(long id,Long owner) {
        return db.sql(SELECT+" WHERE s.id=? AND "+(owner==null?PUBLIC:"s.vendor_id=?"))
                .params(owner==null?List.of(id):List.of(id,owner)).query(ITEM).optional().orElseThrow(ServiceBay::missing);
    }

    Item save(long vendor,Long id,Input in) {
        bay.lock(vendor);
        if(id==null) {
            var key=new GeneratedKeyHolder();
            db.sql("INSERT INTO maintenance_services(name,category,description,location,duration_minutes,price_minor,active,vendor_id) VALUES(?,?,?,?,?,?,?,?)")
                    .params(in.name.strip(),in.category.name(),in.description.strip(),in.location.strip(),in.durationMinutes,in.priceMinor,in.active,vendor)
                    .update(key,"id");
            id=Objects.requireNonNull(key.getKey()).longValue();
        } else {
            db.sql("UPDATE maintenance_services SET name=?,category=?,description=?,location=?,duration_minutes=?,price_minor=?,active=? WHERE vendor_id=? AND id=?")
                    .params(in.name.strip(),in.category.name(),in.description.strip(),in.location.strip(),in.durationMinutes,in.priceMinor,in.active,vendor,id).update();
        }
        return get(id,vendor);
    }

    record Publish(@Positive long serviceId,@NotNull Instant startsAt) {}
    String publish(long vendor,Publish input) {
        bay.lock(vendor);
        var item=get(input.serviceId,vendor);
        if(!item.active) throw busy();
        var start=LocalDateTime.ofInstant(input.startsAt,ZoneOffset.UTC);
        if(start.getSecond()!=0 || start.getNano()!=0 || start.getYear()>9998 ||
                start.isBefore(db.sql("SELECT UTC_TIMESTAMP(6)").query(LocalDateTime.class).single().plusMinutes(15)))
            throw new IdentityFailure(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","Choose a whole minute at least 15 minutes ahead.");
        var end=start.plusMinutes(item.durationMinutes);
        if(db.sql("SELECT EXISTS(SELECT 1 FROM service_slots WHERE vendor_id=? AND offered AND starts_at<? AND ends_at>?)")
                .params(vendor,end,start).query(Boolean.class).single()) throw busy();
        var key=new GeneratedKeyHolder();
        db.sql("INSERT INTO service_slots(vendor_id,service_id,label,location,starts_at,ends_at,price_minor,offered) VALUES(?,?,?,?,?,?,?,TRUE)")
                .params(vendor,input.serviceId,item.name,item.location,start,end,item.priceMinor).update(key,"id");
        return Objects.requireNonNull(key.getKey()).toString();
    }

    void block(long vendor,long slot) {
        if(!db.sql("SELECT EXISTS(SELECT 1 FROM service_slots WHERE id=? AND vendor_id=?)")
                .params(slot,vendor).query(Boolean.class).single()) throw missing();
        bay.lockSlot(slot);
        if(db.sql("SELECT EXISTS(SELECT 1 FROM slot_claims WHERE slot_id=?)").param(slot).query(Boolean.class).single()) throw busy();
        db.sql("UPDATE service_slots SET offered=FALSE WHERE id=? AND vendor_id=?").params(slot,vendor).update();
    }

    @Transactional(readOnly=true)
    Page<Appointment> slots(Long owner,long service,LocalDate day,int page,int size) {
        get(service,owner);
        var args=new HashMap<String,Object>();
        args.put("service",service);
        String where="""
                 FROM service_slots a LEFT JOIN slot_claims c ON c.slot_id=a.id LEFT JOIN bookings b ON b.id=c.booking_id
                 WHERE a.service_id=:service
                """;
        if(owner==null) where+=" AND a.offered AND a.starts_at>=UTC_TIMESTAMP(6)+INTERVAL 15 MINUTE AND (c.slot_id IS NULL OR (b.status='PENDING' AND b.expires_at<=UTC_TIMESTAMP(6)))";
        if(day!=null) {
            var start=day.atStartOfDay(ZoneId.of("Asia/Kolkata")).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
            where+=" AND a.starts_at>=:start AND a.starts_at<:end";
            args.put("start",start);args.put("end",start.plusDays(1));
        }
        long count=db.sql("SELECT COUNT(*)"+where).params(args).query(Long.class).single();
        var rows=db.sql("SELECT a.*,c.slot_id IS NOT NULL AS reserved "+where+" ORDER BY a.starts_at,a.id LIMIT :size OFFSET :offset")
                .params(args).param("size",size).param("offset",(long)page*size)
                .query((r,n)->new Appointment(r.getString("id"),r.getString("service_id"),r.getString("label"),r.getString("location"),
                    r.getObject("starts_at",LocalDateTime.class).toInstant(ZoneOffset.UTC),r.getObject("ends_at",LocalDateTime.class).toInstant(ZoneOffset.UTC),
                    r.getLong("price_minor"),r.getBoolean("offered"),r.getBoolean("reserved") && owner!=null)).list();
        return new Page<>(rows,page,size,count);
    }
}
