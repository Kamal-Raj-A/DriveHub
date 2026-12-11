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
        byte[] signingKey = new byte[32];
        new java.security.SecureRandom().nextBytes(signingKey);
        properties.add("JWT_SIGNING_SECRET", () -> java.util.Base64.getEncoder().encodeToString(signingKey));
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
                VALUES (-1, 'test@example.invalid', 'Test', 'unused-fixture-hash', 'ACTIVE', UTC_TIMESTAMP(), UTC_TIMESTAMP())
                """);
        sql.update("INSERT INTO vendors (id, owner_user_id, business_name, city, approval_status) VALUES (-1, -1, 'Test', 'Pune', 'APPROVED')");
        sql.update("""
                INSERT INTO cars (id, vendor_id, registration_normalized, make, model, city, seats, transmission,
                    daily_rate_minor, approval_status, active)
                VALUES (1, -1, 'TEST-1', 'Fixture', 'Fixture', 'Pune', 4, 'MANUAL', 20000, 'APPROVED', TRUE)
                """);
        sql.update("INSERT INTO car_days VALUES (1, '2040-03-11', NULL, 'Maintenance')");
        assertThatThrownBy(() -> sql.update("INSERT INTO car_days VALUES (1, '2040-03-11', NULL, 'Other')"))
                .isInstanceOf(DuplicateKeyException.class);
        assertThat(sql.update("INSERT INTO car_days VALUES (1, '2040-03-12', NULL, 'Adjacent')")).isEqualTo(1);

        sql.update("""
                INSERT INTO service_slots (id, vendor_id, label, starts_at, ends_at, price_minor, offered)
                VALUES (1, -1, 'Test slot', '2040-03-12 09:00:00', '2040-03-12 10:00:00', 10000, TRUE)
                """);
        for (long bookingId : new long[] {1L, 2L}) {
            sql.update("""
                    INSERT INTO bookings (id, customer_id, vendor_id, kind, slot_id, starts_at, ends_at,
                        status, created_at, expires_at, updated_at, unit_price_minor, quantity, total_minor,
                        currency, request_key, request_hash)
                    VALUES (?, -1, -1, 'SERVICE', 1, '2040-03-12 09:00:00', '2040-03-12 10:00:00',
                        'PENDING', '2040-03-10 10:00:00', '2040-03-10 10:15:00', '2040-03-10 10:00:00',
                        10000, 1, 10000, 'INR', ?, UNHEX(SHA2(?, 256)))
                    """, bookingId, "request-" + bookingId, "request-" + bookingId);
        }
        sql.update("INSERT INTO slot_claims VALUES (1, 1)");
        assertThatThrownBy(() -> sql.update("INSERT INTO slot_claims VALUES (1, 2)"))
                .isInstanceOf(DuplicateKeyException.class);
    }
    @Autowired com.fasterxml.jackson.databind.ObjectMapper json;
    @Autowired org.springframework.security.oauth2.jwt.JwtEncoder signer;
    private final String password = "Only-for-disposable-tests-42";

    private org.springframework.test.web.servlet.ResultActions postJson(String path, Object input) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1" + path)
                .contentType("application/json").content(json.writeValueAsBytes(input)));
    }

    private String login(String email) throws Exception {
        var response = postJson("/auth/login", java.util.Map.of("email", email, "password", password))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).get("accessToken").asText();
    }

    private org.springframework.test.web.servlet.ResultActions authorized(String path, String token) throws Exception {
        return mvc.perform(get("/api/v1" + path).header("Authorization", "Bearer " + token));
    }

    @Test
    void registrationAndLiveRoleChecks() throws Exception {
        var input = java.util.Map.of("email","Vendor@example.invalid","displayName","Owner","password",password,
                "businessName","Workshop","city","Pune");
        var response = postJson("/auth/register/vendor",input).andExpect(status().isCreated())
                .andExpect(jsonPath("$.vendorApplicationStatus").value("PENDING"))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER")).andReturn().getResponse();
        long id = json.readTree(response.getContentAsString()).get("id").asLong();
        String hash = sql.queryForObject("SELECT password_hash FROM users WHERE id=?",String.class,id);
        assertThat(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().matches(password,hash)).isTrue();
        String token = login("vendor@example.invalid");
        authorized("/me",token).andExpect(status().isOk()).andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.email").value("vendor@example.invalid"));
        authorized("/vendor/profile",token).andExpect(status().isForbidden());
        authorized("/admin/vendor-applications",token).andExpect(status().isForbidden());
        sql.update("UPDATE vendors SET approval_status='APPROVED' WHERE owner_user_id=?",id);
        sql.update("INSERT INTO user_roles VALUES (?, 'VENDOR')",id);
        authorized("/vendor/profile",token).andExpect(status().isOk());
        authorized("/admin/vendor-applications",token).andExpect(status().isForbidden());
        sql.update("DELETE FROM user_roles WHERE user_id=? AND role='VENDOR'",id);
        authorized("/vendor/profile",token).andExpect(status().isForbidden());
        sql.update("UPDATE users SET status='DISABLED' WHERE id=?",id);
        authorized("/me",token).andExpect(status().isForbidden());
        postJson("/auth/login",java.util.Map.of("email","vendor@example.invalid","password",password))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registrationAllowlistAndLoginFailures() throws Exception {
        var input = new java.util.HashMap<>(java.util.Map.of("email","Customer@example.invalid","displayName","Customer","password",password));
        postJson("/auth/register",input).andExpect(status().isCreated());
        input.put("email","customer@example.invalid");
        postJson("/auth/register",input).andExpect(status().isConflict());
        input.put("email","attempt@example.invalid");
        input.put("role","ADMIN");
        postJson("/auth/register",input).andExpect(status().isBadRequest());
        input.remove("role");
        input.put("password","short");
        postJson("/auth/register",input).andExpect(status().isBadRequest());
        for (String email : java.util.List.of("customer@example.invalid","absent@example.invalid")) {
            postJson("/auth/login",java.util.Map.of("email",email,"password","incorrect"))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.detail").value("Invalid email or password."));
        }
        authorized("/admin/vendor-applications",login("customer@example.invalid")).andExpect(status().isForbidden());
    }

    @Test
    void concurrentRegistrationCommitsOneAccount() throws Exception {
        var start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.Callable<Integer> register = () -> {
            start.await();
            return postJson("/auth/register",java.util.Map.of("email","race@example.invalid","displayName","Race","password",password))
                    .andReturn().getResponse().getStatus();
        };
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = executor.submit(register);
            var second = executor.submit(register);
            start.countDown();
            assertThat(java.util.List.of(first.get(),second.get())).containsExactlyInAnyOrder(201,409);
        }
    }

    @Test
    void rejectsInvalidBearerCredentials() throws Exception {
        var res = postJson("/auth/register",java.util.Map.of("email","jwt@example.invalid","displayName","JWT","password",password))
                .andExpect(status().isCreated()).andReturn().getResponse();
        var id = json.readTree(res.getContentAsString()).get("id").asText();
        var token = login("jwt@example.invalid");
        int signature = token.lastIndexOf('.') + 1;
        String tampered = token.substring(0,signature) + (token.charAt(signature)=='A' ? "B" : "A") + token.substring(signature+1);
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
        authorized("/me","invalid").andExpect(status().isUnauthorized());
        authorized("/me",tampered).andExpect(status().isUnauthorized());
        for (String variant : java.util.List.of("expired","issuer","audience")) {
            var now = java.time.Instant.now();
            var claims = org.springframework.security.oauth2.jwt.JwtClaimsSet.builder()
                    .subject(id).issuer(variant.equals("issuer") ? "https://other.invalid" : "https://drivehub.local")
                    .audience(java.util.List.of(variant.equals("audience") ? "other" : "drivehub-api"))
                    .issuedAt(now.minusSeconds(60)).expiresAt(now.plusSeconds(variant.equals("expired") ? -1 : 60)).build();
            var header = org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build();
            var invalid = signer.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(header,claims));
            authorized("/me",invalid.getTokenValue()).andExpect(status().isUnauthorized());
        }
    }
}
