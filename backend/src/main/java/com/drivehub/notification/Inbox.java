package com.drivehub.notification;

import com.drivehub.identity.*;
import java.time.*;
import java.util.List;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me/notifications")
class Inbox {
    private final JdbcClient db;
    Inbox(JdbcClient db){this.db=db;}
    record Notice(String id,String message,String destination,Instant createdAt,boolean read){}
    record Page(List<Notice> items,long unread){}
    @GetMapping
    @Transactional(readOnly=true)
    Page list(@AuthenticationPrincipal CurrentUser user,@RequestParam(defaultValue="0") @Min(0) int page){
        var items=db.sql("""
            SELECT id,COALESCE(message,CONCAT('Booking #',booking_id,' · ',IF(booking_status='CONFIRMED',
                'Payment captured and booking confirmed',booking_status))),
                COALESCE(destination,CONCAT('/me/bookings/',booking_id)),created_at,read_at IS NOT NULL
            FROM notifications WHERE recipient_user_id=? ORDER BY created_at DESC,id DESC LIMIT 20 OFFSET ?
            """).params(user.id(),20L*page).query((r,n)->new Notice(r.getString(1),r.getString(2),r.getString(3),
                    r.getObject(4,LocalDateTime.class).toInstant(ZoneOffset.UTC),r.getBoolean(5))).list();
        return new Page(items,db.sql("SELECT COUNT(*) FROM notifications WHERE recipient_user_id=? AND read_at IS NULL")
                .param(user.id()).query(Long.class).single());
    }
    @PutMapping({"/read","/{id}/read"})
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@AuthenticationPrincipal CurrentUser user,@PathVariable(required=false) Long id){
        if(id==null) db.sql("UPDATE notifications SET read_at=UTC_TIMESTAMP(6) WHERE recipient_user_id=? AND read_at IS NULL").param(user.id()).update();
        else if(db.sql("UPDATE notifications SET read_at=COALESCE(read_at,UTC_TIMESTAMP(6)) WHERE recipient_user_id=? AND id=?")
                .params(user.id(),id).update()==0) throw new IdentityFailure(HttpStatus.NOT_FOUND,"NOT_FOUND","Notification unavailable.");
    }
}
