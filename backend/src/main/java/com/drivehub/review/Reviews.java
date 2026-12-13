package com.drivehub.review;

import com.drivehub.identity.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Transactional(readOnly=true)
class Reviews {
    private final JdbcClient db;
    Reviews(JdbcClient db){this.db=db;}
    record Input(@Min(1) @Max(5) int rating,@NotBlank @Size(max=2000) String text){}
    record Decision(@Pattern(regexp="PUBLISHED|HIDDEN") @NotNull String state,@NotBlank @Size(max=500) String reason){}
    record Row(String id,String bookingId,String item,int rating,String text,String state){}
    record Page(List<Row> items,long totalElements,Double average){}
    static IdentityFailure missing(){return new IdentityFailure(HttpStatus.NOT_FOUND,"NOT_FOUND","Record unavailable.");}

    @GetMapping({"/{area:me|admin}/reviews","/{area:cars|services|vendors}/{id}/reviews"})
    Page list(@AuthenticationPrincipal CurrentUser user,@PathVariable String area,@PathVariable(required=false) Long id,
              @RequestParam(required=false) @Pattern(regexp="PUBLISHED|PENDING|HIDDEN") String state,
              @RequestParam(defaultValue="0") @Min(0) int page){
        boolean personal=area.equals("me")||area.equals("admin");
        String where=switch(area){
            case "me" -> "b.customer_id=:owner";
            case "admin" -> state==null?"TRUE":"r.moderation_state=:state";
            case "cars" -> "b.car_id=:id AND r.moderation_state='PUBLISHED'";
            case "services" -> "s.service_id=:id AND r.moderation_state='PUBLISHED'";
            default -> "b.vendor_id=:id AND r.moderation_state='PUBLISHED'";
        };
        String from=" FROM reviews r JOIN bookings b ON b.id=r.booking_id LEFT JOIN service_slots s ON s.id=b.slot_id WHERE "+where;
        var args=new HashMap<String,Object>();
        args.put("owner",user==null?null:user.id());args.put("state",state);args.put("id",id);
        var stats=db.sql("SELECT COUNT(*),AVG(r.rating)"+from).params(args)
                .query((r,n)->new Page(List.of(),r.getLong(1),r.getObject(2,Double.class))).single();
        var rows=db.sql("SELECT r.id,b.id,COALESCE(b.vehicle_label,b.service_label),r.rating,r.review_text,r.moderation_state"+from+
                " ORDER BY r.id DESC LIMIT 10 OFFSET :offset").params(args).param("offset",10L*page)
                .query((r,n)->new Row(r.getString(1),personal?r.getString(2):null,personal?r.getString(3):null,r.getInt(4),r.getString(5),r.getString(6))).list();
        return new Page(rows,stats.totalElements,stats.average);
    }

    @PostMapping("/me/bookings/{id}/review")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    void submit(@AuthenticationPrincipal CurrentUser user,@PathVariable long id,@Valid @RequestBody Input input){
        String status=db.sql("SELECT status FROM bookings WHERE id=? AND customer_id=? FOR UPDATE").params(id,user.id())
                .query(String.class).optional().orElseThrow(Reviews::missing);
        if(!status.equals("COMPLETED")) throw new IdentityFailure(HttpStatus.CONFLICT,"NOT_COMPLETED","Only completed bookings can be reviewed.");
        try {
            db.sql("INSERT INTO reviews(booking_id,rating,review_text,moderation_state,created_at,updated_at) VALUES(?,?,?,'PENDING',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))")
                    .params(id,input.rating,input.text.strip()).update();
        } catch(org.springframework.dao.DuplicateKeyException ex){
            throw new IdentityFailure(HttpStatus.CONFLICT,"ALREADY_REVIEWED","Edit your existing review in My reviews.");
        }
    }

    @PutMapping("/me/reviews/{id}")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void edit(@AuthenticationPrincipal CurrentUser user,@PathVariable long id,@Valid @RequestBody Input input){
        if(db.sql("""
                UPDATE reviews r JOIN bookings b ON b.id=r.booking_id SET r.rating=?,r.review_text=?,
                r.moderation_state='PENDING',r.decided_by=NULL,r.updated_at=UTC_TIMESTAMP(6)
                WHERE r.id=? AND b.customer_id=? AND b.status='COMPLETED'
                """).params(input.rating,input.text.strip(),id,user.id()).update()==0) throw missing();
    }

    @PutMapping("/admin/reviews/{id}/moderation")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void moderate(@AuthenticationPrincipal CurrentUser user,@PathVariable long id,@Valid @RequestBody Decision input){
        if(db.sql("UPDATE reviews SET moderation_state=?,decided_by=?,updated_at=UTC_TIMESTAMP(6) WHERE id=?")
                .params(input.state,user.id(),id).update()==0) throw missing();
        db.sql("INSERT INTO audit_log(actor_user_id,action,target_type,target_id,occurred_at,reason,correlation_id) VALUES(?,?,'REVIEW',?,UTC_TIMESTAMP(6),?,UUID())")
                .params(user.id(),input.state,id,input.reason.strip()).update();
    }
}
