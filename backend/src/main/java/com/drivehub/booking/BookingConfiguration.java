package com.drivehub.booking;

import java.time.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
class BookingConfiguration {
    @Bean Clock rentalClock(JdbcClient jdbc) {
        InstantSource databaseTime = () -> jdbc.sql("SELECT UTC_TIMESTAMP(6)").query(LocalDateTime.class)
                .single().toInstant(ZoneOffset.UTC);
        return databaseTime.withZone(ZoneOffset.UTC);
    }
}
