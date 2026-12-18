package com.drivehub.booking;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import tools.jackson.databind.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class RentalBookingTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withCommand("--log-bin-trust-function-creators=1");
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p) {
        byte[] secret = new byte[32];
        new java.security.SecureRandom().nextBytes(secret);
        p.add("JWT_SIGNING_SECRET", () -> Base64.getEncoder().encodeToString(secret));
        p.add("spring.datasource.url",MYSQL::getJdbcUrl);
        p.add("spring.datasource.username",MYSQL::getUsername);
        p.add("spring.datasource.password",MYSQL::getPassword);
        p.add("spring.data.redis.host",()->"127.0.0.1");
        p.add("spring.data.redis.port",()->1);
        p.add("spring.data.redis.password",()->"");
        p.add("spring.data.redis.connect-timeout",()->"250ms");
        p.add("drivehub.booking.sweep-ms",()->3600000);
        p.add("INVENTORY_LOCK_WAIT_SECONDS",()->1);
    }
    @Autowired JdbcTemplate sql;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtEncoder signer;
    @Autowired RentalJobs jobs;
    @Autowired RentalLifecycle lifecycle;
    @Autowired org.springframework.transaction.PlatformTransactionManager manager;
    @Autowired org.springframework.data.redis.core.StringRedisTemplate redis;

    record Actor(long id,String token) {}
    record Response(int status,JsonNode data) {
        long id() { return data.path("id").asLong(); }
        String code() { return data.path("code").asText(); }
    }
    Actor customer, owner, admin;
    long vendor, car;
    LocalDate pickup = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(30);

    Actor actor(String role) {
        String email=UUID.randomUUID()+"@example.invalid";
        sql.update("INSERT INTO users(verification,email_normalized,display_name,password_hash,status,created_at,updated_at) VALUES ('VERIFIED',?,'Fixture','unused','ACTIVE',UTC_TIMESTAMP(),UTC_TIMESTAMP())",email);
        long id=sql.queryForObject("SELECT id FROM users WHERE email_normalized=?",Long.class,email);
        sql.update("INSERT INTO user_roles VALUES (?,?)",id,role);
        Instant now=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var claims=JwtClaimsSet.builder().issuer("https://drivehub.local").audience(List.of("drivehub-api"))
                .subject(Long.toString(id)).issuedAt(now).expiresAt(now.plusSeconds(900)).build();
        var token=signer.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims));
        return new Actor(id,token.getTokenValue());
    }
    long vendor(Actor owner) {
        sql.update("INSERT INTO vendors(owner_user_id,business_name,city,approval_status) VALUES (?,'Fleet','Pune','APPROVED')",owner.id);
        return sql.queryForObject("SELECT id FROM vendors WHERE owner_user_id=?",Long.class,owner.id);
    }
    long car(long vendor) {
        String reg=UUID.randomUUID().toString().substring(0,20);
        sql.update("""
                INSERT INTO cars(vendor_id,registration_normalized,make,model,city,seats,transmission,daily_rate_minor,approval_status,active,pickup_location)
                VALUES (?,?,'Test','Tourer','Pune',4,'MANUAL',125050,'APPROVED',TRUE,'Station')
                """,vendor,reg);
        return sql.queryForObject("SELECT id FROM cars WHERE registration_normalized=?",Long.class,reg);
    }
    @BeforeEach void fixtures() {
        customer=actor("CUSTOMER"); owner=actor("VENDOR"); admin=actor("ADMIN");
        vendor=vendor(owner); car=car(vendor);
    }
    private Response call(Actor actor, MockHttpServletRequestBuilder req) throws Exception {
        if (actor!=null) req.header("Authorization","Bearer "+actor.token);
        MockHttpServletResponse res=mvc.perform(req).andReturn().getResponse();
        return new Response(res.getStatus(),json.readTree(res.getContentAsByteArray()));
    }
    private Response hold(Actor actor,String key,long car,int first,int end) throws Exception {
        return call(actor,post("/api/v1/me/bookings/rentals").header("Idempotency-Key",key)
                .contentType("application/json").content(json.writeValueAsBytes(Map.of("carId",car,
                        "startDate",pickup.plusDays(first),"endDate",pickup.plusDays(end)))));
    }
    private Response cancel(Actor actor,long id) throws Exception {
        return call(actor,put("/api/v1/me/bookings/"+id+"/cancellation"));
    }
    private int count(String query,Object... args) { return sql.queryForObject(query,Integer.class,args); }
    private int bookings(long car) {return count("SELECT COUNT(*) FROM bookings WHERE car_id=?",car);}
    private int claims(long car) {return count("SELECT COUNT(*) FROM car_days WHERE car_id=?",car);}
    private void overdue(long id) {
        sql.update("UPDATE bookings SET created_at=UTC_TIMESTAMP(6)-INTERVAL 16 MINUTE,expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 MINUTE WHERE id=?",id);
    }

    @Test void quoteDatesSnapshotsAndOwnership() throws Exception {
        var first=hold(customer,"one",car,0,2);
        assertThat(first.status).isEqualTo(201);
        assertThat(Duration.between(Instant.parse(first.data.path("createdAt").asText()),Instant.now()).abs()).isLessThan(Duration.ofSeconds(30));
        long id=first.id();
        assertThat(first.data.path("totalMinor").asLong()).isEqualTo(250100);
        assertThat(first.data.path("quantity").asInt()).isEqualTo(2);
        assertThat(Instant.parse(first.data.path("expiresAt").asText())).isEqualTo(Instant.parse(first.data.path("createdAt").asText()).plusSeconds(900));
        assertThat(count("SELECT COUNT(*) FROM car_days WHERE car_id=? AND rental_date=?",car,pickup.plusDays(2))).isZero();
        assertThat(sql.queryForObject("SELECT DATE_FORMAT(starts_at,'%Y-%m-%d %H:%i:%s') FROM bookings WHERE id=?",String.class,id))
                .isEqualTo(pickup.minusDays(1)+" 18:30:00");
        sql.update("UPDATE cars SET daily_rate_minor=99999,model='Changed',pickup_location='Elsewhere' WHERE id=?",car);
        assertThat(hold(customer,"adjacent",car,2,3).status).isEqualTo(201);
        var own=call(customer,get("/api/v1/me/bookings/"+id));
        assertThat(own.data.path("unitPriceMinor").asLong()).isEqualTo(125050);
        assertThat(own.data.path("vehicle").asText()).isEqualTo("Test Tourer");
        assertThat(own.data.path("pickup").asText()).isEqualTo("Station, Pune");
        assertThat(own.data.has("customerId")).isFalse();
        var other=actor("CUSTOMER"); var otherOwner=actor("VENDOR"); vendor(otherOwner);
        assertThat(call(other,get("/api/v1/me/bookings/"+id)).status).isEqualTo(404);
        assertThat(cancel(other,id).status).isEqualTo(404);
        assertThat(call(otherOwner,get("/api/v1/vendor/bookings/"+id)).status).isEqualTo(404);
        assertThat(call(otherOwner,get("/api/v1/vendor/bookings")).data.path("items")).isEmpty();
        assertThat(call(owner,get("/api/v1/vendor/bookings/"+id)).status).isEqualTo(200);
        assertThat(call(admin,get("/api/v1/admin/bookings/"+id)).status).isEqualTo(200);
        assertThat(call(customer,get("/api/v1/admin/bookings")).status).isEqualTo(403);
        assertThat(hold(admin,"denied",car,3,4).status).isEqualTo(403);
        assertThat(hold(null,"denied",car,3,4).status).isEqualTo(401);
        assertThat(call(owner,get("/api/v1/vendor/bookings").param("status","PENDING")).data.path("totalElements").asInt()).isEqualTo(2);
        assertThat(call(admin,get("/api/v1/admin/bookings").param("from",pickup.plusYears(1).toString())).data.path("items")).isEmpty();
    }

    @Test void rejectsInvalidRangesAndIneligibleListings() throws Exception {
        for (int end : List.of(-1,0,31)) assertThat(hold(customer,"bad",car,0,end).status).isEqualTo(400);
        assertThat(hold(customer,"past",car,-40,-39).status).isEqualTo(400);
        assertThat(hold(customer," ",car,0,1).status).isEqualTo(400);
        sql.update("UPDATE cars SET approval_status='PENDING' WHERE id=?",car);
        assertThat(hold(customer,"hidden",car,0,1).status).isEqualTo(404);
        sql.update("UPDATE cars SET approval_status='APPROVED',active=FALSE WHERE id=?",car);
        assertThat(hold(customer,"hidden",car,0,1).status).isEqualTo(404);
        sql.update("UPDATE cars SET active=TRUE WHERE id=?",car);
        sql.update("UPDATE users SET status='DISABLED' WHERE id=?",owner.id);
        assertThat(hold(customer,"hidden",car,0,1).status).isEqualTo(404);
        assertThat(bookings(car)).isZero();
    }

    @Test void overlappingHoldsAndVendorBlockRace() throws Exception {
        assertThat(hold(customer,"one",car,1,3).status).isEqualTo(201);
        assertThat(hold(customer,"full",car,1,3).code()).isEqualTo("RESOURCE_UNAVAILABLE");
        assertThat(hold(customer,"partial",car,0,2).code()).isEqualTo("RESOURCE_UNAVAILABLE");
        var block=post("/api/v1/vendor/cars/"+car+"/blocks").contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("startDate",pickup.plusDays(4),"endDate",pickup.plusDays(6),"reason","Inspection")));
        var race=parallel(2,i->()->i==0?call(owner,block):hold(customer,"compete",car,4,6));
        assertThat(race.stream().map(Response::status)).containsExactlyInAnyOrder(201,409);
        assertThat(claims(car)).isEqualTo(4);
        sql.update("INSERT INTO car_days VALUES (?,?,NULL,'Maintenance')",car,pickup.plusDays(8));
        assertThat(hold(customer,"blocked",car,7,9).code()).isEqualTo("RESOURCE_UNAVAILABLE");
        assertThat(claims(car)).isEqualTo(5);
    }

    @Test void uniqueConstraintRollsBackBookingAndEarlierDays() throws Exception {
        // Inject a second-day claim between the preflight check and the claim loop, within this disposable DB.
        sql.execute("""
                CREATE TRIGGER inject_collision AFTER INSERT ON bookings FOR EACH ROW
                INSERT INTO car_days(car_id,rental_date,block_reason) VALUES(NEW.car_id,NEW.start_date+INTERVAL 1 DAY,'fixture')
                """);
        try {
            assertThat(hold(customer,"rollback",car,0,3).code()).isEqualTo("RESOURCE_UNAVAILABLE");
            assertThat(bookings(car)).isZero(); assertThat(claims(car)).isZero();
        } finally { sql.execute("DROP TRIGGER inject_collision"); }
        assertThat(hold(customer,"rollback",car,0,3).status).isEqualTo(201);
    }

    @Test void independentCarsAndRequestKeyRaces() throws Exception {
        long second=car(vendor);
        assertThat(parallel(2,i->()->hold(customer,"separate"+i,i==0?car:second,0,1)).stream().map(Response::status))
                .containsOnly(201);
        var duplicate=parallel(8,i->()->hold(customer,"same",car,2,3));
        assertThat(duplicate.stream().filter(r->r.status==201).count()).isOne();
        assertThat(duplicate.stream().filter(r->r.status==200).count()).isEqualTo(7);
        assertThat(duplicate.stream().map(Response::id).distinct().count()).isOne();
        assertThat(hold(customer,"same",car,2,4).code()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        var cross=parallel(2,i->()->hold(customer,"cross",i==0?car:second,4,5));
        assertThat(cross.stream().map(Response::status)).containsExactlyInAnyOrder(201,409);
        assertThat(cross.stream().filter(r->r.status==409).findFirst().orElseThrow().code()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(hold(actor("CUSTOMER"),"same",car,7,8).status).isEqualTo(201);
    }

    @Test void cancellationLazyExpiryAndMultipleSweepers() throws Exception {
        var first=hold(customer,"cancel",car,0,2);
        assertThat(cancel(customer,first.id()).data.path("status").asText()).isEqualTo("CANCELLED");
        assertThat(claims(car)).isZero();
        long next=hold(customer,"replace",car,0,2).id();
        assertThat(cancel(customer,first.id()).status).isEqualTo(200);
        assertThat(hold(customer,"cancel",car,0,2).id()).isEqualTo(first.id());
        assertThat(claims(car)).isEqualTo(2);
        sql.update("INSERT INTO car_days VALUES (?,?,NULL,'Block')",car,pickup.plusDays(2));
        overdue(next);
        var results=parallel(4,i->()->{
            if(i<2) {jobs.sweep();return 204;}
            return i==2 ? cancel(customer,next).status : hold(customer,"fresh",car,0,2).status;
        });
        assertThat(results).containsExactlyInAnyOrder(204,204,409,201);
        assertThat(claims(car)).isEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM car_days WHERE booking_id=?",next)).isZero();
        assertThat(count("SELECT COUNT(*) FROM bookings WHERE id=? AND status='EXPIRED'",next)).isOne();
        long fresh=hold(customer,"fresh",car,0,2).id();
        overdue(fresh);
        assertThat(hold(customer,"lazy",car,0,2).status).isEqualTo(201);
        assertThat(count("SELECT COUNT(*) FROM car_days WHERE booking_id=?",fresh)).isZero();
    }

    @Test void exactDatabaseDeadlineExpiresBeforeCapture() throws Exception {
        long id=hold(customer,"deadline",car,0,1).id();
        var tx=new org.springframework.transaction.support.TransactionTemplate(manager);
        tx.executeWithoutResult(status->{
            // Freeze only this test connection at a whole second so equality is reproducible.
            sql.execute("SET timestamp=1800000000");
            try {
                sql.update("UPDATE bookings SET created_at=UTC_TIMESTAMP(6)-INTERVAL 15 MINUTE,expires_at=UTC_TIMESTAMP(6) WHERE id=?",id);
                var locked=lifecycle.lockForCapture(id);
                assertThat(locked.status()).isEqualTo("EXPIRED");
                assertThat(locked.hasAllClaims()).isFalse();
            } finally {sql.execute("SET timestamp=DEFAULT");}
        });
        assertThat(claims(car)).isZero();
        assertThat(cancel(customer,id).code()).isEqualTo("HOLD_EXPIRED");
    }

    @Test void paymentLockAndCompletionUseOwnedClaims() throws Exception {
        long id=hold(customer,"lifecycle",car,0,2).id();
        var tx=new org.springframework.transaction.support.TransactionTemplate(manager);
        var locked=tx.execute(status->lifecycle.lockForCapture(id));
        assertThat(locked.hasAllClaims()).isTrue();
        assertThat(locked.totalMinor()).isEqualTo(250100);
        // Lifecycle fixture only. There is no capture HTTP route.
        sql.update("UPDATE bookings SET status='CONFIRMED',starts_at=UTC_TIMESTAMP()-INTERVAL 2 DAY,ends_at=UTC_TIMESTAMP()-INTERVAL 1 DAY WHERE id=?",id);
        jobs.sweep();
        assertThat(count("SELECT COUNT(*) FROM bookings WHERE id=? AND status='COMPLETED'",id)).isOne();
        assertThat(claims(car)).isZero();
    }

    @Test void busyCarReturnsRetryableErrorAndOtherCarStillBooks() throws Exception {
        long other=car(vendor);
        try(var connection=MYSQL.createConnection(""); var lock=connection.prepareStatement("SELECT id FROM cars WHERE id=? FOR UPDATE")) {
            connection.setAutoCommit(false);
            lock.setLong(1,car);
            try(var result=lock.executeQuery()) {assertThat(result.next()).isTrue();}
            assertThat(hold(customer,"independent",other,0,1).status).isEqualTo(201);
            var timeout=hold(customer,"busy",car,0,1);
            assertThat(timeout.status).isEqualTo(503);
            assertThat(timeout.code()).isEqualTo("INVENTORY_BUSY");
            assertThat(bookings(car)).isZero();
            connection.rollback();
        }
        assertThat(hold(customer,"busy",car,0,1).status).isEqualTo(201);
    }

    @Test void hundredCustomersWithRedisOffline() throws Exception {
        assertThatThrownBy(()->redis.hasKey("drivehub:booking:test")).isInstanceOf(org.springframework.data.redis.RedisConnectionFailureException.class);
        var actors=IntStream.range(0,100).mapToObj(i->actor("CUSTOMER")).toList();
        var results=parallel(100,i->()->hold(actors.get(i),"stress-"+i,car,0,3));
        long successes=results.stream().filter(r->r.status==201).count();
        long conflicts=results.stream().filter(r->r.status==409 && r.code().equals("RESOURCE_UNAVAILABLE")).count();
        int active=count("SELECT COUNT(*) FROM bookings WHERE car_id=? AND status='PENDING'",car);
        int days=claims(car);
        int duplicateDays=days-count("SELECT COUNT(DISTINCT rental_date) FROM car_days WHERE car_id=?",car);
        int partial=count("""
                SELECT COUNT(*) FROM bookings b WHERE b.car_id=? AND b.quantity<>
                (SELECT COUNT(*) FROM car_days d WHERE d.booking_id=b.id)
                """,car);
        int orphans=count("""
                SELECT COUNT(*) FROM car_days d LEFT JOIN bookings b ON b.id=d.booking_id
                WHERE d.car_id=? AND b.id IS NULL
                """,car);
        System.out.printf("RENTAL_STRESS attempts=%d created=%d conflicts=%d unexpected=%d active=%d bookings=%d claims=%d duplicateDays=%d partial=%d orphans=%d%n",
                results.size(),successes,conflicts,results.size()-successes-conflicts,active,bookings(car),days,duplicateDays,partial,orphans);
        assertThat(successes).isOne(); assertThat(conflicts).isEqualTo(99);
        assertThat(active).isOne(); assertThat(bookings(car)).isOne(); assertThat(days).isEqualTo(3);
        assertThat(duplicateDays).isZero(); assertThat(partial).isZero(); assertThat(orphans).isZero();
    }

    private static <T> List<T> parallel(int size,IntFunction<Callable<T>> action) throws Exception {
        var ready=new CountDownLatch(size);
        var start=new CountDownLatch(1);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks=IntStream.range(0,size).mapToObj(i->pool.submit(()->{
                ready.countDown();
                if (!start.await(30,TimeUnit.SECONDS)) throw new TimeoutException("start barrier");
                return action.apply(i).call();
            })).toList();
            try { assertThat(ready.await(30,TimeUnit.SECONDS)).isTrue(); }
            finally { start.countDown(); }
            var out=new ArrayList<T>();
            for(var task:tasks) out.add(task.get(90,TimeUnit.SECONDS));
            return out;
        }
    }
}
