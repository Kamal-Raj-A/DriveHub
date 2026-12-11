package com.drivehub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class InfrastructureTest {
    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.4.7-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", MYSQL::getJdbcUrl);
        properties.add("spring.datasource.username", MYSQL::getUsername);
        properties.add("spring.datasource.password", MYSQL::getPassword);
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        properties.add("spring.data.redis.password", () -> "");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate sql;

    @Test
    void servesHealthAndDocumentationButDeniesUnconfiguredRoutes() throws Exception {
        mvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/health'].get").exists());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/bookings")).andExpect(status().isUnauthorized());
    }

    @Test
    @Transactional
    void flywayCreatesUniqueCarDayAndServiceSlotClaims() {
        assertThat(sql.queryForObject("SELECT success FROM flyway_schema_history WHERE version = '1'",
                Boolean.class)).isTrue();
        sql.update("""
                INSERT INTO users (id, email_normalized, display_name, password_hash, status, created_at, updated_at)
                VALUES (1, 'test@example.invalid', 'Test', 'unused-fixture-hash', 'ACTIVE', UTC_TIMESTAMP(), UTC_TIMESTAMP())
                """);
        sql.update("INSERT INTO vendors (id, owner_user_id, business_name, city, approval_status) VALUES (1, 1, 'Test', 'Pune', 'APPROVED')");
        sql.update("""
                INSERT INTO cars (id, vendor_id, registration_normalized, make, model, city, seats, transmission,
                    daily_rate_minor, approval_status, active)
                VALUES (1, 1, 'TEST-1', 'Fixture', 'Fixture', 'Pune', 4, 'MANUAL', 20000, 'APPROVED', TRUE)
                """);
        sql.update("INSERT INTO car_days VALUES (1, '2040-03-11', NULL, 'Maintenance')");
        assertThatThrownBy(() -> sql.update("INSERT INTO car_days VALUES (1, '2040-03-11', NULL, 'Other')"))
                .isInstanceOf(DuplicateKeyException.class);
        assertThat(sql.update("INSERT INTO car_days VALUES (1, '2040-03-12', NULL, 'Adjacent')")).isEqualTo(1);

        sql.update("""
                INSERT INTO service_slots (id, vendor_id, label, starts_at, ends_at, price_minor, offered)
                VALUES (1, 1, 'Test slot', '2040-03-12 09:00:00', '2040-03-12 10:00:00', 10000, TRUE)
                """);
        for (long bookingId : new long[] {1L, 2L}) {
            sql.update("""
                    INSERT INTO bookings (id, customer_id, vendor_id, kind, slot_id, starts_at, ends_at,
                        status, created_at, expires_at, updated_at, unit_price_minor, quantity, total_minor,
                        currency, request_key, request_hash)
                    VALUES (?, 1, 1, 'SERVICE', 1, '2040-03-12 09:00:00', '2040-03-12 10:00:00',
                        'PENDING', '2040-03-10 10:00:00', '2040-03-10 10:15:00', '2040-03-10 10:00:00',
                        10000, 1, 10000, 'INR', ?, UNHEX(SHA2(?, 256)))
                    """, bookingId, "request-" + bookingId, "request-" + bookingId);
        }
        sql.update("INSERT INTO slot_claims VALUES (1, 1)");
        assertThatThrownBy(() -> sql.update("INSERT INTO slot_claims VALUES (1, 2)"))
                .isInstanceOf(DuplicateKeyException.class);
    }
}
