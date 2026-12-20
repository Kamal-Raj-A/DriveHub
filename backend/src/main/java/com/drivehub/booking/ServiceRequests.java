package com.drivehub.booking;

import com.drivehub.identity.CurrentUser;
import com.drivehub.identity.IdentityFailure;
import com.drivehub.notification.Delivery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
@Transactional(isolation=Isolation.READ_COMMITTED)
class ServiceRequests {
    private final JdbcTemplate db;
    private final RentalReservations bookings;
    private final Delivery delivery;
    ServiceRequests(JdbcTemplate db,RentalReservations bookings,Delivery delivery){
        this.db=db;this.bookings=bookings;this.delivery=delivery;
    }
    record Workshop(String id,String name,String city){}
    record Option(String id,Instant start,String location,int minutes){}
    record Input(@NotNull UUID reference,@Positive long vendorId,@NotBlank @Size(max=60) String make,
        @NotBlank @Size(max=60) String model,@Min(1900) Integer year,@NotNull LocalDate preferred,
        @NotBlank @Size(min=10,max=1500) String description){}
    record Offer(@Positive int version,@NotBlank @Size(max=150) String service,@Min(5) @Max(480) int minutes,
        @Min(0) @Max(100000000) long labour,@Min(0) @Max(100000000) long parts,
        @NotEmpty @Size(max=6) List<@NotNull @Positive Long> slots,@NotNull Instant expires){}
    record Decision(@Positive int version,@Pattern(regexp="REVIEW|REJECT|CANCEL|DECLINE|ACCEPT") @NotNull String action,
        @Size(max=500) String reason,Long slot){}
    record Entry(String reference,String workshop,String city,String vehicle,String description,LocalDate preferred,
        String status,int version,String service,int minutes,long labour,long parts,Instant expires,
        String reason,String bookingId,String bookingStatus,List<Option> options){}
    record Event(String state,int version,Instant at,String details){}
    record Accepted(String bookingId){}
    private static final String ELIGIBLE="""
        v.approval_status='APPROVED' AND EXISTS(SELECT 1 FROM users u JOIN user_roles r ON r.user_id=u.id
        WHERE u.id=v.owner_user_id AND u.status='ACTIVE' AND r.role='VENDOR')
        AND EXISTS(SELECT 1 FROM maintenance_services m WHERE m.vendor_id=v.id AND m.active)
        """;
    private static final String STATE="""
        CASE WHEN b.status IN ('CONFIRMED','COMPLETED') THEN 'BOOKED'
        WHEN b.status IN ('CANCELLED','EXPIRED') THEN b.status
        WHEN b.status='PENDING' AND b.expires_at<=UTC_TIMESTAMP(6) THEN 'EXPIRED'
        WHEN q.state='QUOTED' AND q.expires<=UTC_TIMESTAMP(6) THEN 'EXPIRED' ELSE q.state END
        """;
    private static final String JOIN=" FROM service_requests q JOIN vendors v ON v.id=q.vendor_id LEFT JOIN bookings b ON b.id=q.booking_id ";
    @GetMapping("/workshops")
    List<Workshop> workshops(){
        return db.query("SELECT id,business_name,city FROM vendors v WHERE "+ELIGIBLE+" ORDER BY city,business_name",
            (r,n)->new Workshop(r.getString(1),r.getString(2),r.getString(3)));
    }
    @GetMapping("/vendor/request-options")
    List<Option> options(@AuthenticationPrincipal CurrentUser actor){
        return db.query("""
            SELECT a.id,a.starts_at,a.location,TIMESTAMPDIFF(MINUTE,a.starts_at,a.ends_at)
            FROM service_slots a JOIN maintenance_services m ON a.service_id=m.id LEFT JOIN slot_claims c ON c.slot_id=a.id
            WHERE a.vendor_id=? AND a.offered AND m.active AND c.slot_id IS NULL AND a.starts_at>UTC_TIMESTAMP()+INTERVAL 15 MINUTE
            ORDER BY a.starts_at LIMIT 200
            """,(r,n)->new Option(r.getString(1),r.getTimestamp(2).toInstant(),r.getString(3),r.getInt(4)),actor.vendorId());
    }
    @GetMapping("/{area:me|vendor|admin}/requests")
    List<Entry> list(@PathVariable String area,@AuthenticationPrincipal CurrentUser actor,@RequestParam(required=false) String status,
            @RequestParam(required=false) String workshop,@RequestParam(required=false) String reference,@Min(0) @RequestParam(defaultValue="0") int page){
        var args=new ArrayList<Object>();
        String where=" WHERE 1=1";
        if(area.equals("me")){where+=" AND q.customer_id=?";args.add(actor.id());}
        if(area.equals("vendor")){where+=" AND q.vendor_id=?";args.add(actor.vendorId());}
        if(status!=null){where+=" AND "+STATE+"=?";args.add(status);}
        if(workshop!=null){where+=" AND v.business_name=?";args.add(workshop);}
        if(reference!=null){where+=" AND q.ref=?";args.add(reference);}
        args.add((long)page*25);
        Map<String,List<Option>> slots=new LinkedHashMap<>();
        var result=db.query("SELECT q.*,v.city,v.business_name,b.status AS bs,"+STATE+" AS visible_state"+JOIN+where+
            " ORDER BY q.created DESC LIMIT 25 OFFSET ?",(r,n)->{
            String key=r.getString("ref");var choices=new ArrayList<Option>();slots.put(key,choices);
            return new Entry(key,r.getString("business_name"),r.getString("city"),r.getString("vehicle"),r.getString("description"),
                r.getDate("preferred").toLocalDate(),r.getString("visible_state"),r.getInt("revision"),r.getString("service"),
                r.getInt("minutes"),r.getLong("labour"),r.getLong("parts"),r.getTimestamp("expires")==null?null:r.getTimestamp("expires").toInstant(),
                r.getString("reason"),r.getString("booking_id"),r.getString("bs"),choices);
        },args.toArray());
        if(!slots.isEmpty())db.query("""
            SELECT o.ref,a.id,a.starts_at,a.location,TIMESTAMPDIFF(MINUTE,a.starts_at,a.ends_at)
            FROM quote_options o JOIN service_slots a ON o.slot_id=a.id JOIN service_requests q ON q.ref=o.ref AND q.revision=o.revision
            WHERE o.ref IN (
            """+String.join(",",Collections.nCopies(slots.size(),"?"))+") ORDER BY a.starts_at",
            (org.springframework.jdbc.core.RowCallbackHandler)r->slots.get(r.getString(1)).add(new Option(r.getString(2),r.getTimestamp(3).toInstant(),r.getString(4),r.getInt(5))),slots.keySet().toArray());
        return result;
    }
    @GetMapping("/admin/requests/{ref}/history")
    List<Event> history(@PathVariable UUID ref){
        return db.query("SELECT state,revision,created,details FROM request_events WHERE ref=? ORDER BY id",
            (r,n)->new Event(r.getString(1),r.getInt(2),r.getTimestamp(3).toInstant(),r.getString(4)),ref.toString());
    }
    private void audit(String ref,long actor,String details){
        db.update("INSERT INTO request_events(ref,actor,state,revision,details) SELECT ref,?,state,revision,? FROM service_requests WHERE ref=?",actor,details,ref);
    }
    private IdentityFailure conflict(){return new IdentityFailure(CONFLICT,"REQUEST_CONFLICT","Refresh the request. Check its status, expiry and available times.");}
    @PostMapping("/me/requests")
    @ResponseStatus(CREATED)
    void create(@Valid @RequestBody Input i,@AuthenticationPrincipal CurrentUser user){
        String ref=i.reference.toString();
        if(i.preferred.isBefore(LocalDate.now(ZoneId.of("Asia/Kolkata")))||i.year!=null&&i.year>Year.now().getValue()+1||i.description.strip().length()<10)
            throw new IdentityFailure(BAD_REQUEST,"INVALID_REQUEST","Check your preferred date, year and description.");
        String vehicle=i.make.strip()+" "+i.model.strip()+(i.year==null?"":" "+i.year);
        var owner=db.queryForList("SELECT v.owner_user_id FROM vendors v WHERE v.id=? AND "+ELIGIBLE+" FOR UPDATE",Long.class,i.vendorId);
        if(owner.isEmpty())throw conflict();
        try{
            db.update("INSERT INTO service_requests(ref,customer_id,vendor_id,vehicle,preferred,description) VALUES(?,?,?,?,?,?)",ref,user.id(),i.vendorId,vehicle,i.preferred,i.description);
        }catch(org.springframework.dao.DuplicateKeyException duplicate){
            if(db.queryForObject("SELECT COUNT(*) FROM service_requests WHERE ref=? AND customer_id=? AND vendor_id=? AND vehicle=? AND preferred=? AND description=?",Integer.class,
                ref,user.id(),i.vendorId,vehicle,i.preferred,i.description)==1)return;
            throw conflict();
        }
        audit(ref,user.id(),"Submitted");
        delivery.notify(owner.getFirst(),"request:"+ref,"New workshop request for "+vehicle,"/vendor/requests?ref="+ref,
                "A customer has submitted a workshop request.");
    }
    private record Locked(long customer,long vendor,String state,int revision,String booking){}
    private Locked locked(String ref,CurrentUser actor,boolean vendor){
        return db.query("SELECT customer_id,vendor_id,state,revision,booking_id FROM service_requests WHERE ref=? AND "+
            (vendor?"vendor_id":"customer_id")+"=? FOR UPDATE",(r,n)->new Locked(r.getLong(1),r.getLong(2),r.getString(3),r.getInt(4),r.getString(5)),
            ref,vendor?actor.vendorId():actor.id()).stream().findFirst().orElseThrow(Bookings::missing);
    }
    @PutMapping("/vendor/requests/{id}/quote") @ResponseStatus(NO_CONTENT)
    void quote(@PathVariable UUID id,@Valid @RequestBody Offer o,@AuthenticationPrincipal CurrentUser actor){
        String ref=id.toString();
        var q=locked(ref,actor,true);long total=o.labour+o.parts;
        if(total<100||total>100000000||o.version!=q.revision||!List.of("REQUESTED","UNDER_REVIEW","QUOTED").contains(q.state))throw conflict();
        var shop=db.queryForList("SELECT business_name FROM vendors v WHERE id=? AND "+ELIGIBLE+" FOR UPDATE",String.class,q.vendor);
        if(shop.isEmpty()||new HashSet<>(o.slots).size()!=o.slots.size())throw conflict();
        for(long slot:o.slots){
            if(db.update("""
                INSERT INTO quote_options(ref,revision,slot_id)
                SELECT ?,?,a.id FROM service_slots a JOIN maintenance_services m ON m.id=a.service_id
                WHERE a.id=? AND a.vendor_id=? AND m.active AND a.offered AND TIMESTAMPDIFF(MINUTE,a.starts_at,a.ends_at)>=?
                AND a.starts_at>UTC_TIMESTAMP()+INTERVAL 15 MINUTE AND NOT EXISTS(SELECT 1 FROM slot_claims WHERE slot_id=a.id)
                """,ref,q.revision+1,slot,q.vendor,o.minutes)!=1)throw conflict();
        }
        var expiry=java.sql.Timestamp.from(o.expires);
        if(db.update("""
            UPDATE service_requests SET revision=revision+1,state='QUOTED',service=?,minutes=?,labour=?,parts=?,expires=?
            WHERE ref=? AND (expires IS NULL OR expires>UTC_TIMESTAMP(6)) AND ?>UTC_TIMESTAMP(6)
            """,o.service,o.minutes,o.labour,o.parts,expiry,ref,expiry)!=1)throw conflict();
        audit(ref,actor.id(),o.toString());
        String summary="Quote ready · INR "+java.math.BigDecimal.valueOf(total,2);
        delivery.notify(q.customer,"quote:"+ref+":"+o.version,summary+" · "+shop.getFirst(),"/me/requests?ref="+ref,summary);
    }
    @PostMapping("/{area:me|vendor}/requests/{id}/decision")
    Accepted decide(@PathVariable String area,@PathVariable UUID id,@Valid @RequestBody Decision d,@AuthenticationPrincipal CurrentUser actor){
        boolean vendor=area.equals("vendor");String ref=id.toString();
        var q=locked(ref,actor,vendor);
        if(d.version!=q.revision)throw conflict();
        if(!vendor&&"ACCEPT".equals(d.action)&&d.slot!=null){
            if(q.booking!=null)return new Accepted(q.booking);
            if(!q.state.equals("QUOTED"))throw conflict();
            long booking=bookings.quotedAppointment(actor.id(),ref,d.slot,q.vendor);
            if(db.update("UPDATE service_requests SET state='ACCEPTED',booking_id=? WHERE ref=? AND expires>UTC_TIMESTAMP(6)",booking,ref)!=1)throw conflict();
            audit(ref,actor.id(),"Booking "+booking);
            return new Accepted(""+booking);
        }
        boolean open=List.of("REQUESTED","UNDER_REVIEW").contains(q.state);
        String next=switch(d.action){
            case "REVIEW" -> vendor&&q.state.equals("REQUESTED")?"UNDER_REVIEW":null;
            case "REJECT" -> vendor&&open&&d.reason!=null&&!d.reason.isBlank()?"REJECTED":null;
            case "CANCEL" -> !vendor&&(open||q.state.equals("QUOTED"))?"CANCELLED":null;
            case "DECLINE" -> !vendor&&q.state.equals("QUOTED")?"DECLINED":null;
            default -> null;
        };
        if(next==null||db.update("UPDATE service_requests SET state=?,revision=revision+1,reason=? WHERE ref=? AND (expires IS NULL OR expires>UTC_TIMESTAMP(6))",next,d.reason,ref)!=1)throw conflict();
        audit(ref,actor.id(),d.reason==null?next:d.reason);
        if(vendor)delivery.notify(q.customer,"decision:"+ref+":"+next,"Request "+next.replace('_',' '),"/me/requests?ref="+ref);
        return new Accepted(null);
    }
}
