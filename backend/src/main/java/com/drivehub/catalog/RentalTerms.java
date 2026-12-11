package com.drivehub.catalog;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class RentalTerms {
    public record Terms(long vendorId, String vehicle, String pickup, long dailyRateMinor) {}
    private final JdbcClient jdbc;

    RentalTerms(JdbcClient jdbc) { this.jdbc = jdbc; }

    public Terms forApprovedCar(long carId) {
        return jdbc.sql("""
                SELECT c.vendor_id, CONCAT(c.make,' ',c.model), CONCAT_WS(', ',c.pickup_location,c.city),
                       c.daily_rate_minor
                """ + CatalogRepository.FROM + " WHERE c.id=? AND " + CatalogRepository.PUBLIC)
                .param(carId).query((rs, n) -> new Terms(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4)))
                .optional().orElseThrow(CatalogService::missing);
    }
}
