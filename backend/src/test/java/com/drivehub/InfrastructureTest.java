package com.drivehub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class InfrastructureTest {
    @org.junit.jupiter.api.BeforeEach void isolatePeerQuotas(){
        for(String group:java.util.List.of("register","login","security")) catalogRedis.delete("drivehub:limit:"+group+":ip:127.0.0.1");
    }
    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.4.7-alpine"))
            .withExposedPorts(6379);

    @Container
    static final GenericContainer<?> MAILPIT = new GenericContainer<>(DockerImageName.parse("axllent/mailpit:v1.27.8"))
            .withExposedPorts(1025,8025);

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry properties) {
        byte[] signingKey = new byte[32];
        new java.security.SecureRandom().nextBytes(signingKey);
        properties.add("drivehub.test-mail-port", () -> MAILPIT.getMappedPort(1025));
        properties.add("JWT_SIGNING_SECRET", () -> java.util.Base64.getEncoder().encodeToString(signingKey));
        properties.add("spring.datasource.url", MYSQL::getJdbcUrl);
        properties.add("spring.datasource.username", MYSQL::getUsername);
        properties.add("spring.datasource.password", MYSQL::getPassword);
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        properties.add("spring.data.redis.password", () -> "");
    }

    @Autowired MockMvc mvc;

    @Test void rejectsUnknownRegistrationFieldsAndCrossOriginAccess() throws Exception {
        postJson("/auth/register", java.util.Map.of("displayName","Example","email","extra@example.invalid",
                "password",password,"role","ADMIN"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(get("/api/v1/admin/dashboard").header("Origin","https://other.example.invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test void loginQuotaFollowsNormalizedAccountAcrossPeers() throws Exception {
        String email = "quota@example.invalid";
        String digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(email.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        String key = "drivehub:limit:login:account:" + digest;
        catalogRedis.opsForValue().set(key, "19", java.time.Duration.ofMinutes(1));
        for (int i = 0; i < 2; i++) {
            String peer = "192.0.2." + (30 + i);
            var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/login")
                    .with(req -> { req.setRemoteAddr(peer); return req; }).contentType("application/json")
                    .content(new tools.jackson.databind.ObjectMapper().writeValueAsBytes(java.util.Map.of(
                            "email", i == 0 ? email : "Quota@example.invalid", "password", java.util.UUID.randomUUID().toString())));
            var response = mvc.perform(request).andReturn().getResponse();
            assertThat(response.getStatus()).isEqualTo(i == 0 ? 401 : 429);
            if (i == 1) assertThat(response.getHeader("Retry-After")).isNotBlank();
        }
        assertThat(catalogRedis.opsForValue().get(key)).isEqualTo("21");
    }

    @Test void rejectsOversizedDtoBeforeValidation() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/register")
                .with(req -> { req.setRemoteAddr("192.0.2.70"); return req; })
                .contentType("application/json").content(" ".repeat(256 * 1024) + "{}"))
                .andExpect(status().is(413)).andExpect(jsonPath("$.code").value("BODY_TOO_LARGE"));
    }

    @Test void redisThrottleIgnoresForwardedAddress() throws Exception {
        for(int i=0;i<16;i++){
            var response=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/register")
                    .with(req->{req.setRemoteAddr("192.0.2.4");return req;}).header("X-Forwarded-For","192.0.2."+i)
                    .contentType("application/json").content("{}")).andReturn().getResponse();
            assertThat(response.getStatus()).isEqualTo(i==15?429:400);
            if(i==15) assertThat(response.getHeader("Retry-After")).isNotBlank();
        }
        assertThat(catalogRedis.hasKey("drivehub:limit:register:ip:192.0.2.4")).isTrue();
    }
    @Autowired JdbcTemplate sql;

    @Test void registrationLimitFollowsAccountAcrossPeers() throws Exception {
        for(int i=0;i<5;i++){
            String address="192.0.2."+(100+i);
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/register")
                    .with(req->{req.setRemoteAddr(address);return req;}).contentType("application/json")
                    .content(json.writeValueAsBytes(java.util.Map.of("displayName","Example","email","signup-limit@example.invalid",
                            "password",password)))).andExpect(status().is(i<4 ? 202 : 429));
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM users WHERE email_normalized=?",
                Long.class,"signup-limit@example.invalid")).isOne();
    }

    @Test void sharedMailBudgetIsAtomicAcrossRecipientsActorsAndPeers() throws Exception {
        // Only exercise the quota script on disposable Redis. No transport is involved.
        var quota=new com.drivehub.notification.MailQuota(catalogRedis,
                new org.springframework.mock.env.MockEnvironment().withProperty("MAIL_MODE","SMTP"));
        assertThat(quota.permit("fixture@example.invalid",null,null)).isFalse();
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(8)){
            var jobs=new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
            for(int i=0;i<16;i++){
                String email=i%2==0 ? "q.uota+"+i+"@gmail.com" : "quota@googlemail.com";
                jobs.add(pool.submit(()->quota.permit(email,"192.0.2.1",1L)));
            }
            int n=0;
            for(var result:jobs)if(result.get())n++;
            assertThat(n).isEqualTo(6);
        }
        for(int i=6;i<30;i++){
            String address="account"+i+"@drivehub.dev";
            if(i==10)assertThat(quota.permit(address,"192.0.2.1",2L)).isFalse();
            if(i==20)assertThat(quota.permit(address,"192.0.2.42",1L)).isFalse();
            assertThat(quota.permit(address,"192.0.2."+(1+i/10),1L+i/20)).isTrue();
        }
        assertThat(quota.permit("extra@drivehub.dev","192.0.2.99",9L)).isFalse();
        assertThat(catalogRedis.opsForZSet().size("drivehub:{mail}:day")).isEqualTo(30);
        assertThat(catalogRedis.getExpire("drivehub:{mail}:day")).isBetween(86000L,86400L);
    }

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
                VALUES (-1, -1, 'TEST-1', 'Fixture', 'Fixture', 'Pune', 4, 'MANUAL', 20000, 'APPROVED', TRUE)
                """);
        sql.update("INSERT INTO car_days VALUES (-1, '2040-03-11', NULL, 'Maintenance')");
        assertThatThrownBy(() -> sql.update("INSERT INTO car_days VALUES (-1, '2040-03-11', NULL, 'Other')"))
                .isInstanceOf(DuplicateKeyException.class);
        assertThat(sql.update("INSERT INTO car_days VALUES (-1, '2040-03-12', NULL, 'Adjacent')")).isEqualTo(1);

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
    @Autowired tools.jackson.databind.ObjectMapper json;
    @Autowired org.springframework.security.oauth2.jwt.JwtEncoder signer;
    private final String password = "Only-for-disposable-tests-42";

    private org.springframework.test.web.servlet.ResultActions postJson(String path, Object input) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1" + path)
                .contentType("application/json").content(json.writeValueAsBytes(input)));
    }

    private String login(String email) throws Exception {
        sql.update("UPDATE users SET verification='VERIFIED' WHERE email_normalized=? AND verification='PENDING'",email);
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
        postJson("/auth/register/vendor",input).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").doesNotExist()).andExpect(jsonPath("$.roles").doesNotExist());
        long id = accountId("vendor@example.invalid");
        assertThat(sql.queryForObject("SELECT approval_status FROM vendors WHERE owner_user_id=?",String.class,id)).isEqualTo("PENDING");
        assertThat(sql.queryForList("SELECT role FROM user_roles WHERE user_id=?",String.class,id)).containsExactly("CUSTOMER");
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
        String first=postJson("/auth/register",input).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        input.put("email","customer@example.invalid");
        postJson("/auth/register",input).andExpect(status().isAccepted()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(first));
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
    @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void concurrentRegistrationCommitsOneAccount(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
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
            assertThat(java.util.List.of(first.get(),second.get())).containsExactly(202,202);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM users WHERE email_normalized=?",Long.class,"race@example.invalid")).isOne();
        }
        assertThat(output.getAll()).doesNotContain("race@example.invalid");
    }

    @Test
    void rejectsInvalidBearerCredentials() throws Exception {
        postJson("/auth/register",java.util.Map.of("email","jwt@example.invalid","displayName","JWT","password",password))
                .andExpect(status().isAccepted());
        var id = Long.toString(accountId("jwt@example.invalid"));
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
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    org.springframework.jdbc.core.simple.JdbcClient catalogSql;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    org.springframework.data.redis.core.StringRedisTemplate catalogRedis;

    private org.springframework.test.web.servlet.ResultActions carCall(
            org.springframework.http.HttpMethod method, String path, String token, Object body) throws Exception {
        var call = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(method,"/api/v1"+path);
        if(token!=null) call.header("Authorization","Bearer "+token);
        if(body!=null) call.contentType("application/json").content(json.writeValueAsBytes(body));
        return mvc.perform(call);
    }

    private long accountId(String email) {
        return sql.queryForObject("SELECT id FROM users WHERE email_normalized=?",Long.class,email);
    }

    private String vendor(String email, boolean approved) throws Exception {
        postJson("/auth/register/vendor",java.util.Map.of("email",email,"displayName","Fleet owner",
                "password",password,"businessName","Fleet","city","Pune")).andExpect(status().isAccepted());
        if(approved) {
            long id=accountId(email);
            sql.update("UPDATE vendors SET approval_status='APPROVED' WHERE owner_user_id=?",id);
            sql.update("INSERT INTO user_roles VALUES (?, 'VENDOR')",id);
        }
        return login(email);
    }

    private java.util.Map<String,Object> listingInput(String registration,String model,int rate) {
        var data=new java.util.HashMap<String,Object>();
        data.put("make","Phase Four"); data.put("model",model); data.put("registration",registration);
        data.put("year",2024); data.put("vehicleType","SUV"); data.put("fuel","HYBRID");
        data.put("transmission","AUTOMATIC"); data.put("seats",5); data.put("city","Pune");
        data.put("pickupLocation","Station"); data.put("dailyPrice",rate); data.put("description","Test listing");
        data.put("imageUrls",java.util.List.of());
        return data;
    }

    @Test
    void catalogOwnershipModerationSearchAndRedis() throws Exception {
        var post=org.springframework.http.HttpMethod.POST;
        var put=org.springframework.http.HttpMethod.PUT;
        var read=org.springframework.http.HttpMethod.GET;
        var delete=org.springframework.http.HttpMethod.DELETE;
        String owner=vendor("catalog-owner@example.invalid",true);
        String other=vendor("catalog-other@example.invalid",true);
        String pending=vendor("catalog-pending@example.invalid",false);
        postJson("/auth/register",java.util.Map.of("email","catalog-operator@example.invalid","password",password,
                "displayName","Catalog operator")).andExpect(status().isAccepted());
        long adminId=accountId("catalog-operator@example.invalid");
        sql.update("INSERT INTO user_roles VALUES (?, 'ADMIN')",adminId);
        String admin=login("catalog-operator@example.invalid");
        carCall(post,"/vendor/cars",pending,listingInput("PHASE4-1","Tourer",1500)).andExpect(status().isForbidden());
        var invalid=listingInput("PHASE4-1","Tourer",1500);
        invalid.put("imageUrls",java.util.List.of("http://example.invalid/car.jpg"));
        carCall(post,"/vendor/cars",owner,invalid).andExpect(status().isBadRequest());
        var first=listingInput("PHASE4-1","Tourer",1500);
        String id=json.readTree(carCall(post,"/vendor/cars",owner,first).andExpect(status().isCreated())
                .andExpect(jsonPath("$.approvalStatus").value("PENDING")).andReturn().getResponse().getContentAsString())
                .at("/car/id").asText();
        carCall(post,"/vendor/cars",owner,first).andExpect(status().isConflict());
        carCall(put,"/vendor/cars/"+id,other,first).andExpect(status().isNotFound());
        carCall(read,"/cars/"+id,null,null).andExpect(status().isNotFound());
        carCall(read,"/admin/cars",owner,null).andExpect(status().isForbidden());
        String decision="/admin/cars/"+id+"/decision";
        carCall(put,decision,admin,java.util.Map.of("decision","REJECTED")).andExpect(status().isBadRequest());
        carCall(put,decision,admin,java.util.Map.of("decision","REJECTED","reason","Fix details")).andExpect(status().isOk());
        carCall(put,decision,admin,java.util.Map.of("decision","APPROVED")).andExpect(status().isConflict());
        first.put("description","Corrected details");
        carCall(put,"/vendor/cars/"+id,owner,first).andExpect(status().isOk()).andExpect(jsonPath("$.approvalStatus").value("PENDING"));
        mvc.perform(get("/api/v1/cars/filters")).andExpect(status().isOk());
        assertThat(catalogRedis.hasKey("drivehub:catalog:options:v1")).isTrue();
        carCall(put,decision,admin,java.util.Map.of("decision","APPROVED")).andExpect(status().isOk());
        assertThat(catalogRedis.hasKey("drivehub:catalog:options:v1")).isFalse();
        carCall(read,"/cars/"+id,null,null).andExpect(status().isOk()).andExpect(jsonPath("$.registration").doesNotExist());
        String cheaper=json.readTree(carCall(post,"/vendor/cars",owner,listingInput("PHASE4-2","Sprint",1000)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).at("/car/id").asText();
        carCall(put,"/admin/cars/"+cheaper+"/decision",admin,java.util.Map.of("decision","APPROVED")).andExpect(status().isOk());
        var search=get("/api/v1/cars").param("make","Phase Four").param("city","Pune").param("fuel","HYBRID")
                .param("vehicleType","SUV").param("seats","5").param("transmission","AUTOMATIC")
                .param("minDailyRateMinor","90000").param("maxDailyRateMinor","160000").param("sort","PRICE_ASC").param("size","1");
        org.mockito.Mockito.clearInvocations(catalogSql);
        mvc.perform(search).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].id").value(cheaper));
        org.mockito.Mockito.verify(catalogSql,org.mockito.Mockito.times(2)).sql(org.mockito.ArgumentMatchers.anyString());
        for(var check:java.util.Map.of("/cars/"+id+"/reviews",2,"/admin/bookings",2,"/admin/dashboard",12).entrySet()){
            org.mockito.Mockito.clearInvocations(catalogSql);
            carCall(read,check.getKey(),admin,null).andExpect(status().isOk());
            org.mockito.Mockito.verify(catalogSql,org.mockito.Mockito.times(check.getValue())).sql(org.mockito.ArgumentMatchers.anyString());
        }
        mvc.perform(search.param("page","1")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(id));
        carCall(delete,"/admin/cars/"+cheaper,admin,null).andExpect(status().isNoContent());
        carCall(read,"/cars/"+cheaper,null,null).andExpect(status().isNotFound());

        String blocks="/vendor/cars/"+id+"/blocks";
        var occupied=java.util.Map.of("startDate","2040-07-11","endDate","2040-07-12","reason","Inspection");
        carCall(post,blocks,owner,occupied).andExpect(status().isCreated());
        carCall(post,blocks,owner,java.util.Map.of("startDate","2040-07-10","endDate","2040-07-13","reason","Overlap"))
                .andExpect(status().isConflict());
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM car_days WHERE car_id=?",Integer.class,id)).isEqualTo(1);
        mvc.perform(get("/api/v1/cars/"+id+"/availability").param("startDate","2040-07-10").param("endDate","2040-07-11"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(true)).andExpect(jsonPath("$.quoteMinor").value(150000));
        mvc.perform(get("/api/v1/cars/"+id+"/availability").param("startDate","2040-07-11").param("endDate","2040-07-12"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false));
        mvc.perform(get("/api/v1/cars").param("make","Phase Four").param("startDate","2040-07-11").param("endDate","2040-07-12"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/v1/cars").param("startDate","2040-07-11").param("endDate","2040-08-11"))
                .andExpect(status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1"+blocks)
                .header("Authorization","Bearer "+owner).param("startDate","2040-07-11").param("endDate","2040-07-12"))
                .andExpect(status().isNoContent());
        try {
            org.mockito.Mockito.doThrow(new org.springframework.data.redis.RedisConnectionFailureException("Test outage"))
                    .when(catalogRedis).opsForValue();
            mvc.perform(get("/api/v1/cars/filters")).andExpect(status().isOk()).andExpect(jsonPath("$.makes[0]").value("Phase Four"));
        } finally { org.mockito.Mockito.reset(catalogRedis); }
        String racePath="/api/v1"+blocks;
        var raceStart=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.Callable<Integer> competingBlock=()->{
            raceStart.await();
            return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(racePath)
                    .header("Authorization","Bearer "+owner).contentType("application/json")
                    .content(json.writeValueAsBytes(occupied))).andReturn().getResponse().getStatus();
        };
        try (var workers=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a=workers.submit(competingBlock);
            var b=workers.submit(competingBlock);
            raceStart.countDown();
            assertThat(java.util.List.of(a.get(),b.get())).containsExactlyInAnyOrder(201,409);
        }
        sql.update("UPDATE users SET status='DISABLED' WHERE id=?", accountId("catalog-owner@example.invalid"));
        carCall(read,"/cars/"+id,null,null).andExpect(status().isNotFound());
    }

    private final java.util.Set<String> seen = new java.util.HashSet<>();
    private tools.jackson.databind.JsonNode mailbox(String path) throws Exception {
        var uri=java.net.URI.create("http://127.0.0.1:"+MAILPIT.getMappedPort(8025)+"/api/v1/"+path);
        var connection=uri.toURL().openConnection();
        connection.setConnectTimeout(2000);
        connection.setReadTimeout(2000);
        try(var in=connection.getInputStream()){return json.readTree(in);}
    }
    private String delivered(String email,String subject) throws Exception {
        for(int attempt=0;attempt<60;attempt++){
            for(var m:mailbox("messages?limit=100").path("messages")){
                if(!m.path("Subject").asText().equals("DriveHub – "+subject)
                        || !email.equals(m.path("To").path(0).path("Address").asText())) continue;
                String id=m.path("ID").asText();
                if(!seen.add(id))continue;
                var body=mailbox("message/"+id);
                assertThat(body.path("HTML").asText().contains("DriveHub")).isTrue();
                assertThat(body.path("Text").asText().contains("Support:")).isTrue();
                return body.path("Text").asText();
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Expected isolated SMTP message was missing");
    }

    @Test void cooldownRetainsOriginalCodeAndVerificationSendsNotice() throws Exception {
        String email="cooldown@example.invalid",code=signup(email);
        postJson("/auth/resend",java.util.Map.of("email",email)).andExpect(status().isNoContent());
        assertThat(verifyCode(email,code)).isEqualTo(204);
        delivered(email,"Email verified");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM account_challenges WHERE email=?",Long.class,email)).isZero();
    }

    @Test void vendorDecisionsReachTheApplicantOnce() throws Exception {
        String operator="decisions@example.invalid";
        assertThat(verifyCode(operator,signup(operator))).isEqualTo(204);
        sql.update("INSERT INTO user_roles VALUES (?, 'ADMIN')",accountId(operator));
        String admin=login(operator);
        for(String decision:java.util.List.of("APPROVED","REJECTED")){
            String email="applicant-"+decision.toLowerCase(java.util.Locale.ROOT)+"@example.invalid";
            vendor(email,false);
            long owner=accountId(email);
            Long id=sql.queryForObject("SELECT id FROM vendors WHERE owner_user_id=?",Long.class,owner);
            for(int i=0;i<2;i++){
                carCall(org.springframework.http.HttpMethod.PUT,"/admin/vendors/"+id+"/decision",admin,
                        java.util.Map.of("decision",decision,"reason","Fixture review"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.approvalStatus").value(decision));
            }
            assertThat(delivered(email,"Vendor application decision").contains(decision)).isTrue();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM notifications WHERE recipient_user_id=? AND event_key=?",
                    Long.class,owner,"vendor:"+id)).isOne();
            int count=0;
            for(var m:mailbox("messages?limit=100").path("messages")){
                if(m.path("Subject").asText().endsWith("Vendor application decision")
                        && email.equals(m.path("To").path(0).path("Address").asText()))count++;
            }
            assertThat(count).isOne();
        }
    }

    @Test void operatorAndVendorRecoveryKeepTheirRoles() throws Exception {
        for(String role:java.util.List.of("VENDOR","ADMIN")){
            String email="recovery-"+role.toLowerCase(java.util.Locale.ROOT)+"@example.invalid";
            if(role.equals("VENDOR")) vendor(email,true);
            else {
                assertThat(verifyCode(email,signup(email))).isEqualTo(204);
                sql.update("INSERT INTO user_roles VALUES (?, 'ADMIN')",accountId(email));
            }
            postJson("/auth/reset-password",resetBody(email)).andExpect(status().isNoContent());
            delivered(email,"Password reset");
            postJson("/auth/login",java.util.Map.of("email",email,"password",password+"X"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.user.roles",org.hamcrest.Matchers.hasItem(role)));
        }
    }

    private String signup(String email)throws Exception{
        postJson("/auth/register",java.util.Map.of("email",email,"displayName","Security","password",password)).andExpect(status().isAccepted());
        return delivered(email,"Verify your email address").split(" is ")[1].substring(0,6);
    }
    private int verifyCode(String email,String code)throws Exception{
        return postJson("/auth/verify",java.util.Map.of("email",email,"code",code)).andReturn().getResponse().getStatus();
    }
    @Test void codeRaceAndUnverifiedDenial()throws Exception{
        String email="code@example.invalid",code=signup(email);
        postJson("/auth/login",java.util.Map.of("email",email,"password",password)).andExpect(status().isForbidden());
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var a=pool.submit(()->verifyCode(email,code));
            var b=pool.submit(()->verifyCode(email,code));
            assertThat(java.util.List.of(a.get(),b.get())).containsExactlyInAnyOrder(204,400);
        }
        assertThat(verifyCode(email,code)).isEqualTo(400);
        authorized("/me",login(email)).andExpect(status().isOk());
    }
    @Test void attemptsResendAndExpiry()throws Exception{
        String email="retry@example.invalid",code=signup(email);
        for(int i=0;i<5;i++)assertThat(verifyCode(email,code.equals("000000")?"111111":"000000")).isEqualTo(400);
        assertThat(verifyCode(email,code)).isEqualTo(400);
        sql.update("UPDATE account_challenges SET issued_at=UTC_TIMESTAMP()-INTERVAL 2 MINUTE WHERE email=?",email);

        postJson("/auth/resend",java.util.Map.of("email",email)).andExpect(status().isNoContent());
        String next=delivered(email,"Verify your email address").split(" is ")[1].substring(0,6);
        assertThat(verifyCode(email,code)).isEqualTo(400);
        sql.update("UPDATE account_challenges SET expires_at=UTC_TIMESTAMP() WHERE email=?",email);
        assertThat(verifyCode(email,next)).isEqualTo(400);
        for(int i=0;i<3;i++)postJson("/auth/resend",java.util.Map.of("email",email)).andExpect(status().isNoContent());
        postJson("/auth/resend",java.util.Map.of("email",email)).andExpect(status().isTooManyRequests());
    }
    private java.util.Map<String,String> resetBody(String email)throws Exception{

        postJson("/auth/forgot-password",java.util.Map.of("email",email)).andExpect(status().isOk());
        String token=delivered(email,"Reset your password").split("#")[1].substring(0,43);
        return java.util.Map.of("token",token,"password",password+"X","confirm",password+"X");
    }
    @Test void resetRaceAndSessionRevocation()throws Exception{
        String email="reset@example.invalid";signup(email);
        String jwt=login(email);
        var expired=resetBody(email);
        sql.update("UPDATE account_challenges SET expires_at=UTC_TIMESTAMP() WHERE email=?",email);
        postJson("/auth/reset-password",expired).andExpect(status().isBadRequest());
        var body=resetBody(email);
        java.util.concurrent.Callable<Integer> submit=()->postJson("/auth/reset-password",body).andReturn().getResponse().getStatus();
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var a=pool.submit(submit);var b=pool.submit(submit);
            assertThat(java.util.List.of(a.get(),b.get())).containsExactlyInAnyOrder(204,400);
        }
        authorized("/me",jwt).andExpect(status().isUnauthorized());
        postJson("/auth/reset-password",body).andExpect(status().isBadRequest());
        postJson("/auth/login",java.util.Map.of("email",email,"password",password+"X")).andExpect(status().isOk());
    }
    @Test void changePreservesRoles()throws Exception{
        var body=java.util.Map.of("current",password,"password",password+"X","confirm",password+"X");
        postJson("/me/password",body).andExpect(status().isUnauthorized());
        String email="change@example.invalid",jwt=vendor(email,true);
        carCall(org.springframework.http.HttpMethod.POST,"/me/password",jwt,body).andExpect(status().isNoContent());
        authorized("/me",jwt).andExpect(status().isUnauthorized());
        postJson("/auth/login",java.util.Map.of("email",email,"password",password+"X")).andExpect(status().isOk())
            .andExpect(jsonPath("$.user.vendorApplicationStatus").value("APPROVED"));
    }
}
