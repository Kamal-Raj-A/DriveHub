package com.drivehub.booking;

import static com.drivehub.booking.Bookings.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
class BookingQueries {
    enum Scope { CUSTOMER, VENDOR, ADMIN }
    record Access(Scope scope, long owner) {}
    static final String STATE = "CASE WHEN status='PENDING' AND expires_at<=UTC_TIMESTAMP(6) THEN 'EXPIRED' ELSE status END";
    private static final String SELECT = """
            SELECT ends_at<=UTC_TIMESTAMP(6) AS ended,id,kind,slot_id,service_label,starts_at,ends_at,car_id,vehicle_label,pickup_label,start_date,end_date,unit_price_minor,quantity,
                   total_minor,currency,created_at,expires_at,starts_at>UTC_TIMESTAMP(6) AS before_start,
                   CASE WHEN EXISTS(SELECT 1 FROM payment_orders o JOIN payment_cases c ON c.order_id=o.id WHERE o.booking_id=bookings.id AND c.state='OPEN') THEN 'UNDER_REVIEW'
                        WHEN EXISTS(SELECT 1 FROM payment_orders o JOIN payments p ON p.applied_order_id=o.id WHERE o.booking_id=bookings.id) THEN 'CAPTURED'
                        WHEN EXISTS(SELECT 1 FROM payment_orders o JOIN payments p ON p.order_id=o.id WHERE o.booking_id=bookings.id AND p.provider_status='failed') THEN 'FAILED'
                        ELSE COALESCE((SELECT IF(o.state='READY','ORDER_READY','PROCESSING') FROM payment_orders o WHERE o.booking_id=bookings.id),'NOT_STARTED') END AS payment_status,
            """ + STATE + " AS current_state FROM bookings";
    private final JdbcClient jdbc;
    BookingQueries(JdbcClient jdbc) { this.jdbc = jdbc; }

    private View map(ResultSet rs, int row) throws SQLException {
        var state = Status.valueOf(rs.getString("current_state"));
        return new View(rs.getString("id"), rs.getString("kind"), rs.getString("car_id"), rs.getString("vehicle_label"),
                rs.getString("pickup_label"), rs.getObject("start_date", LocalDate.class), rs.getObject("end_date", LocalDate.class),
                rs.getLong("unit_price_minor"), rs.getInt("quantity"), rs.getLong("total_minor"), rs.getString("currency"),
                state, rs.getObject("created_at", LocalDateTime.class).toInstant(ZoneOffset.UTC),
                rs.getObject("expires_at", LocalDateTime.class).toInstant(ZoneOffset.UTC), state == Status.PENDING || state == Status.CONFIRMED && rs.getBoolean("before_start"), rs.getString("payment_status"),
                rs.getString("slot_id"),rs.getString("service_label"),rs.getObject("starts_at",LocalDateTime.class).toInstant(ZoneOffset.UTC),
                rs.getObject("ends_at",LocalDateTime.class).toInstant(ZoneOffset.UTC),
                state==Status.CONFIRMED && rs.getString("slot_id")!=null && rs.getBoolean("ended"));
    }

    private String scope(Access access, Map<String,Object> params) {
        String where = " WHERE 1=1";
        if (access.scope() == Scope.ADMIN) return where;
        params.put("owner", access.owner());
        return where + (access.scope() == Scope.VENDOR ? " AND vendor_id=:owner" : " AND customer_id=:owner");
    }

    View detail(Access access, long id) {
        var params = new HashMap<String,Object>();
        params.put("id", id);
        return jdbc.sql(SELECT + scope(access, params) + " AND id=:id").params(params)
                .query(this::map).optional().orElseThrow(Bookings::missing);
    }

    Page list(Access access, Kind kind, boolean upcoming, Status status, LocalDate from, LocalDate to, int page, int size) {
        if (from != null && to != null && !from.isBefore(to)) throw invalid("End of filter must follow its start.");
        var params = new HashMap<String,Object>();
        String where = scope(access, params);
        if(upcoming) where+=" AND starts_at>=UTC_TIMESTAMP(6)";
        if (kind != null) { where += " AND kind=:kind"; params.put("kind",kind.name()); }
        if (status != null) { where += " AND (" + STATE + ")=:state"; params.put("state", status.name()); }
        if (from != null) { where += " AND COALESCE(start_date,DATE(starts_at+INTERVAL 330 MINUTE))>=:fromDate"; params.put("fromDate", from); }
        if (to != null) { where += " AND COALESCE(start_date,DATE(starts_at+INTERVAL 330 MINUTE))<:toDate"; params.put("toDate", to); }
        long total = jdbc.sql("SELECT COUNT(*) FROM bookings" + where).params(params).query(Long.class).single();
        var items = jdbc.sql(SELECT + where + (upcoming?" ORDER BY starts_at,id":" ORDER BY created_at DESC,id DESC")+" LIMIT :size OFFSET :offset")
                .params(params).param("size",size).param("offset",(long)page * size).query(this::map).list();
        return new Page(items, page, size, total);
    }
}
