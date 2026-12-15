package com.drivehub.reporting;

import com.drivehub.identity.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
class Dashboard {
    private final JdbcClient db;
    Dashboard(JdbcClient db){this.db=db;}
    record Point(LocalDate day,long gross){}
    record Report(Map<String,Long> counts,Map<String,Long> statuses,List<Point> trend){}
    private long count(String query,Map<String,Object> args){
        return db.sql("SELECT COUNT(*) FROM "+query).params(args).query(Long.class).single();
    }
    @GetMapping("/api/v1/{area:vendor|admin}/dashboard")
    @Transactional(readOnly=true)
    Report report(@AuthenticationPrincipal CurrentUser user,@PathVariable String area,
                  @RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to){
        boolean admin=area.equals("admin");
        if(!admin && !user.approvedVendor()) throw new IdentityFailure(HttpStatus.FORBIDDEN,"FORBIDDEN","Vendor approval required.");
        if(from!=null && to!=null && from.isAfter(to)) throw new IdentityFailure(HttpStatus.BAD_REQUEST,"INVALID_RANGE","Check the dates.");
        var args=new HashMap<String,Object>();
        String scope=admin?"TRUE":"vendor_id=:vendor";
        if(!admin) args.put("vendor",user.vendorId());
        String period=" WHERE "+(admin?"TRUE":"b.vendor_id=:vendor");
        if(from!=null){args.put("start",from.atStartOfDay().minusMinutes(330));period+=" AND b.created_at>=:start";}
        if(to!=null){args.put("end",to.plusDays(1).atStartOfDay().minusMinutes(330));period+=" AND b.created_at<:end";}
        var metrics=new LinkedHashMap<String,Long>();
        if(admin){
            metrics.put("Customers",count("user_roles WHERE role='CUSTOMER'",args));
            metrics.put("Pending vendors",count("vendors WHERE approval_status='PENDING'",args));
            metrics.put("Approved vendors",count("vendors WHERE approval_status='APPROVED'",args));
            metrics.put("Pending listings",count("cars WHERE approval_status='PENDING'",args));
        }
        long cars=count("cars WHERE "+scope,args), active=count("cars WHERE active AND "+scope,args);
        metrics.put("Total cars",cars);metrics.put("Active cars",active);metrics.put("Inactive cars",cars-active);
        metrics.put("Published services",count("maintenance_services s JOIN vendors v ON v.id=s.vendor_id JOIN users u ON u.id=v.owner_user_id WHERE s.active AND u.status='ACTIVE' AND v.approval_status='APPROVED' " +
                "AND EXISTS (SELECT 1 FROM user_roles ur WHERE ur.user_id=u.id AND ur.role='VENDOR') AND "+scope,args));
        metrics.put("Upcoming appointments",count("bookings WHERE status='CONFIRMED' AND kind='SERVICE' AND starts_at>=UTC_TIMESTAMP(6) AND "+scope,args));
        metrics.put("Reconciliation exceptions",count("payment_cases c LEFT JOIN payment_orders o ON o.id=c.order_id LEFT JOIN bookings b ON b.id=o.booking_id WHERE c.state='OPEN' AND c.reason<>'PAID_CANCELLATION' AND "+scope,args));
        String base=" FROM bookings b LEFT JOIN payment_orders o ON o.booking_id=b.id LEFT JOIN payments p ON p.applied_order_id=o.id ";
        String gross="COALESCE(SUM(p.observed_amount_minor),0)";
        String refund="EXISTS(SELECT 1 FROM payment_cases c WHERE c.payment_id=p.id AND c.reason='PAID_CANCELLATION' AND ";
        var amounts=db.sql("SELECT COUNT(IF(b.kind='RENTAL',1,NULL)),COUNT(IF(b.kind='SERVICE',1,NULL)),"+gross+
                ",SUM(IF("+refund+"c.refund_confirmed),p.observed_amount_minor,0)),SUM(IF("+refund+"c.state='OPEN'),p.observed_amount_minor,0))"+base+period)
                .params(args).query((r,n)->new long[]{r.getLong(1),r.getLong(2),r.getLong(3),r.getLong(4),r.getLong(5)}).single();
        metrics.put("Rentals",amounts[0]);metrics.put("Service bookings",amounts[1]);
        metrics.put("Gross captured",amounts[2]);metrics.put("Confirmed refunds",amounts[3]);
        metrics.put("Net revenue",amounts[2]-amounts[3]);metrics.put("Pending refund review",amounts[4]);
        var states=new LinkedHashMap<String,Long>();
        db.sql("SELECT IF(status='PENDING' AND expires_at<=UTC_TIMESTAMP(6),'EXPIRED',status),COUNT(*) FROM bookings b"+period+" GROUP BY 1")
            .params(args).query((r,n)->states.put(r.getString(1),r.getLong(2))).list();
        var trend=db.sql("SELECT DATE(b.created_at+INTERVAL 330 MINUTE),"+gross+base+period+" AND p.id IS NOT NULL GROUP BY 1 ORDER BY 1 DESC LIMIT 90")
            .params(args).query((r,n)->new Point(r.getObject(1,LocalDate.class),r.getLong(2))).list();
        return new Report(metrics,states,trend.reversed());
    }
}
