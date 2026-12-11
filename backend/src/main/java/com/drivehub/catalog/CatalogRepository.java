package com.drivehub.catalog;

import static com.drivehub.catalog.CatalogModels.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class CatalogRepository {
    static final String FROM = " FROM cars c JOIN vendors v ON v.id=c.vendor_id JOIN users u ON u.id=v.owner_user_id ";
    static final String SELECT = "SELECT c.*, v.business_name ";
    static final String PUBLIC = "c.active AND c.approval_status='APPROVED' AND v.approval_status='APPROVED' AND u.status='ACTIVE'";
    static final String DAYS = "d.car_id=c.id AND d.rental_date>=:startDate AND d.rental_date<:endDate";
    static final String OCCUPIED = "(d.booking_id IS NULL OR b.status='CONFIRMED' OR (b.status='PENDING' AND b.expires_at>UTC_TIMESTAMP(6)))";
    private final JdbcClient jdbc;
    private final ObjectMapper json;
    CatalogRepository(JdbcClient jdbc, ObjectMapper json) { this.jdbc=jdbc; this.json=json; }

    Page<CarView> search(Search s) {
        var params = new LinkedHashMap<String,Object>();
        var where = new StringBuilder(" WHERE ").append(PUBLIC);
        filter(where,params,"city","c.city","=",s.city());
        filter(where,params,"make","c.make","=",s.make());
        filter(where,params,"vehicleType","c.vehicle_type","=",s.vehicleType());
        filter(where,params,"fuel","c.fuel","=",s.fuel());
        filter(where,params,"transmission","c.transmission","=",s.transmission());
        filter(where,params,"seats","c.seats","=",s.seats());
        filter(where,params,"minRate","c.daily_rate_minor",">=",s.minDailyRateMinor());
        filter(where,params,"maxRate","c.daily_rate_minor","<=",s.maxDailyRateMinor());
        if (s.startDate()!=null) {
            params.put("startDate",s.startDate()); params.put("endDate",s.endDate());
            where.append(" AND NOT EXISTS (SELECT 1 FROM car_days d LEFT JOIN bookings b ON b.id=d.booking_id WHERE ")
                    .append(DAYS).append(" AND ").append(OCCUPIED).append(")");
        }
        String order = switch (Objects.requireNonNullElse(s.sort(),Sort.RECENT)) {
            case RECENT -> "c.created_at DESC, c.id DESC";
            case PRICE_ASC -> "c.daily_rate_minor ASC, c.id ASC";
            case PRICE_DESC -> "c.daily_rate_minor DESC, c.id DESC";
        };
        return page(where.toString(),params,order,s.page(),s.size(),(row,n)->car(row));
    }

    Page<Listing> listings(Long vendor, String status, Boolean active, int page, int size) {
        var params = new LinkedHashMap<String,Object>();
        var where = new StringBuilder(" WHERE 1=1");
        filter(where,params,"vendor","c.vendor_id","=",vendor);
        filter(where,params,"status","c.approval_status","=",status);
        filter(where,params,"active","c.active","=",active);
        return page(where.toString(),params,"c.created_at DESC, c.id DESC",page,size,(row,n)->listing(row));
    }

    private <T> Page<T> page(String where, Map<String,Object> params, String order, Integer page, Integer size,
                             org.springframework.jdbc.core.RowMapper<T> mapper) {
        int index=Objects.requireNonNullElse(page,0), limit=Objects.requireNonNullElse(size,20);
        long total=jdbc.sql("SELECT COUNT(*)"+FROM+where).params(params).query(Long.class).single();
        var rows=jdbc.sql(SELECT+FROM+where+" ORDER BY "+order+" LIMIT :limit OFFSET :offset")
                .params(params).param("limit",limit).param("offset",(long)index*limit).query(mapper).list();
        return new Page<>(rows,index,limit,total);
    }

    CarView publicCar(long id) {
        return jdbc.sql(SELECT+FROM+" WHERE c.id=:id AND "+PUBLIC).param("id",id).query((row,n)->car(row))
                .optional().orElseThrow(CatalogService::missing);
    }

    Listing owned(long id, long vendor) {
        return jdbc.sql(SELECT+FROM+" WHERE c.id=:id AND c.vendor_id=:vendor").param("id",id).param("vendor",vendor)
                .query((row,n)->listing(row)).optional().orElseThrow(CatalogService::missing);
    }

    Listing listing(long id) {
        return jdbc.sql(SELECT+FROM+" WHERE c.id=:id").param("id",id).query((row,n)->listing(row))
                .optional().orElseThrow(CatalogService::missing);
    }

    Filters filters() {
        String where=FROM+" WHERE "+PUBLIC;
        return new Filters(distinct("city",where),distinct("make",where),distinct("transmission",where));
    }

    private List<String> distinct(String field,String where) {
        return jdbc.sql("SELECT DISTINCT c."+field+where+" ORDER BY c."+field).query(String.class).list();
    }

    static void filter(StringBuilder where, Map<String,Object> params, String key, String column, String op, Object value) {
        if (value == null || value instanceof String str && str.isBlank()) return;
        where.append(" AND ").append(column).append(op).append(':').append(key);
        params.put(key,value instanceof Enum<?> e ? e.name() : value);
    }

    String images(List<String> urls) {
        try { return json.writeValueAsString(urls); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Unable to encode listing images",ex); }
    }

    private CarView car(ResultSet row) throws SQLException {
        String images=row.getString("image_urls");
        List<String> urls=List.of();
        if (images!=null) {
            try { urls=json.readValue(images,new TypeReference<List<String>>() {}); }
            catch (JsonProcessingException ex) { throw new SQLException("Invalid listing images",ex); }
        }
        long rate=row.getLong("daily_rate_minor");
        return new CarView(row.getString("id"),row.getString("business_name"),row.getString("make"),
                row.getString("model"),row.getObject("model_year",Integer.class),row.getString("vehicle_type"),
                row.getString("fuel"),row.getString("transmission"),row.getInt("seats"),row.getString("city"),
                row.getString("pickup_location"),rate,java.math.BigDecimal.valueOf(rate,2),row.getString("description"),urls);
    }

    private Listing listing(ResultSet row) throws SQLException {
        return new Listing(car(row),row.getString("registration_normalized"),row.getString("approval_status"),
                row.getBoolean("active"),row.getString("decision_reason"));
    }
}
