package com.drivehub.payment;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import tools.jackson.databind.*;
import com.drivehub.booking.RentalLifecycle;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntFunction;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.*;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class PaymentIntegrationTest {
    @Container static final MySQLContainer MYSQL=new MySQLContainer("mysql:8.4").withCommand("--log-bin-trust-function-creators=1");
    static final String SECRET=UUID.randomUUID().toString(), WEBHOOK=UUID.randomUUID().toString();
    @DynamicPropertySource static void setup(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url",MYSQL::getJdbcUrl);p.add("spring.datasource.username",MYSQL::getUsername);
        p.add("spring.datasource.password",MYSQL::getPassword);
        var key=new byte[48];new java.security.SecureRandom().nextBytes(key);
        p.add("JWT_SIGNING_SECRET",()->Base64.getEncoder().encodeToString(key));
        p.add("spring.data.redis.password",()->"");p.add("spring.data.redis.port",()->1);
        p.add("drivehub.payments.razorpay.enabled",()->true);
        p.add("drivehub.payments.razorpay.key-id",()->"rzp_test_fixture");
        p.add("drivehub.payments.razorpay.key-secret",()->SECRET);
        p.add("drivehub.payments.razorpay.webhook-secret",()->WEBHOOK);
        p.add("drivehub.payments.sweep-ms",()->3600000);
    }
    @MockitoBean PaymentGateway gateway;
    @MockitoBean org.springframework.mail.javamail.JavaMailSender mail;

    @Test void cancellationAndPaymentEachSendOnceDespiteReplay() throws Exception {
        ready();
        for(int i=0;i<2;i++)assertThat(send("mail"+booking,"payment.captured",capture())).isEqualTo(204);
        for(int i=0;i<2;i++)assertThat(call(buyer,put(url()+"/cancellation"),null).status).isEqualTo(200);
        var messages=org.mockito.ArgumentCaptor.forClass(org.springframework.mail.javamail.MimeMessagePreparator.class);
        verify(mail,timeout(5000).times(2)).send(messages.capture());
        var subjects=new java.util.HashSet<String>();
        for(var prepare:messages.getAllValues()){
            var message=new jakarta.mail.internet.MimeMessage(jakarta.mail.Session.getInstance(new Properties()));
            prepare.prepare(message);
            subjects.add(message.getSubject());
            String plain=((jakarta.mail.Multipart)message.getContent()).getBodyPart(0).getContent().toString();
            assertThat(plain).contains("Booking #"+booking);
            if(message.getSubject().endsWith("confirmed"))assertThat(plain).contains("Test Mode","No real money");
        }
        assertThat(subjects).containsExactlyInAnyOrder("DriveHub – Rental confirmed","DriveHub – Rental cancelled");
    }

    @Test void smtpFailureCannotReverseCapture() throws Exception {
        doThrow(new org.springframework.mail.MailAuthenticationException("fixture"))
                .when(mail).send(any(org.springframework.mail.javamail.MimeMessagePreparator.class));
        ready();
        assertThat(send("failed-mail"+booking,"payment.captured",capture())).isEqualTo(204);
        verify(mail,timeout(5000)).send(any(org.springframework.mail.javamail.MimeMessagePreparator.class));
        assertThat(state()).isEqualTo("CONFIRMED");
    }
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired MockMvc mvc;
    @Autowired JwtEncoder signer;
    @Autowired PaymentRecovery recovery;
    @Autowired CaptureLedger ledger;
    @Autowired RentalLifecycle rentals;
    @Autowired org.springframework.transaction.PlatformTransactionManager manager;

    record Actor(long id,String token) {}
    record Response(int status,JsonNode body) {}
    Actor buyer,vendor,other;
    long car,booking;
    String provider,payment;
    String url() {return "/api/v1/me/bookings/"+booking;}
    long num(String sql,Object...args) {return db.queryForObject(sql,Long.class,args);}
    String state() {return db.queryForObject("SELECT status FROM bookings WHERE id=?",String.class,booking);}
    Actor actor(String role) {
        String email=UUID.randomUUID()+"@example.invalid";
        db.update("INSERT INTO users(verification,email_normalized,display_name,password_hash,status,created_at,updated_at) VALUES ('VERIFIED',?,'Fixture','unused','ACTIVE',UTC_TIMESTAMP(),UTC_TIMESTAMP())",email);
        long id=num("SELECT id FROM users WHERE email_normalized=?",email);
        db.update("INSERT INTO user_roles VALUES (?,?)",id,role);
        var now=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var claims=JwtClaimsSet.builder().issuer("https://drivehub.local").audience(List.of("drivehub-api"))
                .subject(""+id).issuedAt(now).expiresAt(now.plusSeconds(900)).build();
        return new Actor(id,signer.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims)).getTokenValue());
    }
    Response call(Actor who,MockHttpServletRequestBuilder req,Object body) throws Exception {
        if(who!=null) req.header("Authorization","Bearer "+who.token);
        if(body!=null) req.contentType("application/json").content(json.writeValueAsBytes(body));
        var r=mvc.perform(req).andReturn().getResponse();
        return new Response(r.getStatus(),json.readTree(r.getContentAsByteArray()));
    }
    long hold(Actor who) throws Exception {
        var start=LocalDate.now(ZoneOffset.UTC).plusDays(30);
        var r=call(who,post("/api/v1/me/bookings/rentals").header("Idempotency-Key",UUID.randomUUID().toString()),
                Map.of("carId",car,"startDate",start,"endDate",start.plusDays(2)));
        assertThat(r.status).isEqualTo(201);return r.body.path("id").asLong();
    }
    @BeforeEach void fixture() throws Exception {
        buyer=actor("CUSTOMER");other=actor("CUSTOMER");vendor=actor("VENDOR");
        db.update("INSERT INTO vendors(owner_user_id,business_name,city,approval_status) VALUES (?,'Fleet','Pune','APPROVED')",vendor.id);
        long v=num("SELECT id FROM vendors WHERE owner_user_id=?",vendor.id);
        String reg=UUID.randomUUID().toString().substring(0,20);
        db.update("""
                INSERT INTO cars(vendor_id,registration_normalized,make,model,city,seats,transmission,daily_rate_minor,approval_status,active)
                VALUES (?,?,'Test','Rental','Pune',4,'MANUAL',12500,'APPROVED',TRUE)
                """,v,reg);
        car=num("SELECT id FROM cars WHERE registration_normalized=?",reg);booking=hold(buyer);
        provider="order_Test"+booking;payment="pay_Test"+booking;
        when(gateway.create(anyString(),anyLong())).thenAnswer(i->{
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return new PaymentGateway.Order(provider,i.getArgument(0),i.getArgument(1),"INR");
        });
    }
    Response order() throws Exception {return call(buyer,post(url()+"/payment-order"),null);}
    void ready() throws Exception {assertThat(order().status).isEqualTo(201);}
    PaymentGateway.Evidence capture() {return new PaymentGateway.Evidence(payment,provider,25000,"INR","captured",true);}
    static String sign(String key,byte[] bytes) throws Exception {
        Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(bytes));
    }
    byte[] payload(String type,PaymentGateway.Evidence e) throws Exception {
        var fields=Map.of("id",e.id(),"order_id",e.order(),"amount",e.amount(),"currency",e.currency(),"captured",e.captured(),"status",e.status());
        return json.writeValueAsBytes(Map.of("event",type,"payload",Map.of("payment",Map.of("entity",fields))));
    }
    int webhook(String event,byte[] bytes,String signature) throws Exception {
        var req=post("/api/v1/webhooks/razorpay").header("x-razorpay-event-id",event)
                .contentType("application/json").content(bytes);
        if(signature!=null) req.header("X-Razorpay-Signature",signature);
        return mvc.perform(req).andReturn().getResponse().getStatus();
    }
    int send(String event,String type,PaymentGateway.Evidence e) throws Exception {
        byte[] bytes=payload(type,e);return webhook(event,bytes,sign(WEBHOOK,bytes));
    }
    Response callback(Actor who,String order,String signature) throws Exception {
        return call(who,post(url()+"/payment-verification"),Map.of("razorpay_order_id",order,"razorpay_payment_id",payment,"razorpay_signature",signature));
    }
    String checkoutSign() throws Exception {return sign(SECRET,(provider+"|"+payment).getBytes(StandardCharsets.UTF_8));}
    static <T> List<T> race(int count,IntFunction<Callable<T>> tasks) throws Exception {
        var ready=new CountDownLatch(count);var start=new CountDownLatch(1);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var work=new ArrayList<Future<T>>();
            for(int n=0;n<count;n++){var task=tasks.apply(n);work.add(pool.submit(()->{ready.countDown();start.await(30,TimeUnit.SECONDS);return task.call();}));}
            try {assertThat(ready.await(30,TimeUnit.SECONDS)).isTrue();} finally {start.countDown();}
            var results=new ArrayList<T>();for(var job:work) results.add(job.get(45,TimeUnit.SECONDS));return results;
        }
    }
    @Test void reactivationRequiresOwnerAndFreshApproval() throws Exception {
        var path="/api/v1/vendor/cars/"+car;
        assertThat(call(vendor,delete(path),null).status).isEqualTo(204);
        assertThat(call(buyer,put(path+"/reactivation"),null).status).isEqualTo(403);
        Actor rival=actor("VENDOR");
        db.update("INSERT INTO vendors(owner_user_id,business_name,city,approval_status) VALUES (?,'Other','Pune','APPROVED')",rival.id);
        assertThat(call(rival,put(path+"/reactivation"),null).status).isEqualTo(404);
        assertThat(call(vendor,put(path+"/reactivation"),null).body.path("approvalStatus").asText()).isEqualTo("PENDING");
        assertThat(call(vendor,put(path+"/reactivation"),null).status).isEqualTo(409);
        assertThat(call(null,get("/api/v1/cars/"+car),null).status).isEqualTo(404);
        assertThat(call(actor("ADMIN"),put("/api/v1/admin/cars/"+car+"/decision"),Map.of("decision","APPROVED")).status).isEqualTo(200);
        assertThat(call(null,get("/api/v1/cars/"+car),null).status).isEqualTo(200);
        assertThat(state()).isEqualTo("PENDING");
    }

    @Test void reviewsRaceModerationAndEditing() throws Exception {
        var input=Map.of("rating",4,"text","<b>Comfortable</b>");
        assertThat(call(buyer,post(url()+"/review"),input).status).isEqualTo(409);
        db.update("UPDATE bookings SET status='COMPLETED' WHERE id=?",booking);
        assertThat(call(other,post(url()+"/review"),input).status).isEqualTo(404);
        assertThat(call(buyer,post(url()+"/review"),Map.of("rating",6,"text","Bad")).status).isEqualTo(400);
        assertThat(race(2,i->()->call(buyer,post(url()+"/review"),input).status)).containsExactlyInAnyOrder(201,409);
        long id=num("SELECT id FROM reviews WHERE booking_id=?",booking);
        var admin=actor("ADMIN");
        String route="/api/v1/admin/reviews/"+id+"/moderation",feed="/api/v1/cars/"+car+"/reviews";
        assertThat(call(vendor,put("/api/v1/me/reviews/"+id),input).status).isEqualTo(403);
        assertThat(call(other,put("/api/v1/me/reviews/"+id),input).status).isEqualTo(404);
        for(String op:List.of("PUBLISHED","HIDDEN")){
            assertThat(call(admin,put(route),Map.of("state",op,"reason","Manual check")).status).isEqualTo(204);
            var result=call(null,get(feed),null);
            assertThat(result.status).isEqualTo(200);
            assertThat(result.body.path("average").asInt()).isEqualTo(op.equals("PUBLISHED")?4:0);
        }
        assertThat(num("SELECT COUNT(*) FROM audit_log WHERE target_type='REVIEW' AND target_id=?",id)).isEqualTo(2);
        assertThat(call(buyer,put("/api/v1/me/reviews/"+id),input).status).isEqualTo(204);
        assertThat(call(buyer,get("/api/v1/me/reviews"),null).body.path("items").get(0).path("state").asText()).isEqualTo("PENDING");
    }

    @Test void inboxScopeAndReplay() throws Exception {
        ready();
        for(int i=0;i<2;i++)send("notice"+booking,"payment.captured",capture());
        String path="/api/v1/me/notifications";
        var data=call(buyer,get(path),null).body;
        assertThat(data.path("unread").asLong()).isEqualTo(2);
        String read=path+"/"+data.path("items").get(0).path("id").asText()+"/read";
        assertThat(call(other,put(read),null).status).isEqualTo(404);
        assertThat(call(buyer,put(read),null).status).isEqualTo(204);
        assertThat(call(buyer,get(path),null).body.path("unread").asLong()).isOne();
        assertThat(call(buyer,put(path+"/read"),null).status).isEqualTo(204);
        assertThat(call(buyer,get(path),null).body.path("unread").asLong()).isZero();
    }

    @Test void dashboardIsolationAndRefund() throws Exception {
        var admin=actor("ADMIN");
        String path="/api/v1/vendor/dashboard";
        assertThat(call(vendor,get("/api/v1/admin/dashboard"),null).status).isEqualTo(403);
        assertThat(call(admin,get("/api/v1/admin/dashboard"),null).status).isEqualTo(200);
        ready();send("dashboard"+booking,"payment.captured",capture());
        send("extra"+booking,"payment.captured",new PaymentGateway.Evidence(payment+"extra",provider,25000,"INR","captured",true));
        var counts=call(vendor,get(path),null).body.path("counts");
        assertThat(counts.path("Gross captured").asLong()).isEqualTo(25000);
        assertThat(counts.path("Reconciliation exceptions").asLong()).isOne();
        var rival=actor("VENDOR");
        db.update("INSERT INTO vendors(owner_user_id,business_name,city,approval_status) VALUES (?,'Other','Pune','APPROVED')",rival.id);
        assertThat(call(rival,get(path),null).body.path("counts").path("Gross captured").asLong(-1)).isZero();
        assertThat(call(buyer,put(url()+"/cancellation"),null).status).isEqualTo(200);
        assertThat(call(vendor,get(path),null).body.path("counts").path("Pending refund review").asLong()).isEqualTo(25000);
        long id=num("SELECT id FROM payment_cases WHERE case_key=?","refund:"+payment);
        assertThat(call(admin,put("/api/v1/admin/payment-cases/"+id+"/resolution"),Map.of("reference","fixture","note","verified","refundConfirmed",true)).status).isEqualTo(204);
        assertThat(call(vendor,get(path),null).body.path("counts").path("Net revenue").asLong(-1)).isZero();
    }

    @Test void redisOfflineLimitsOrders() throws Exception {
        ready();
        for(int i=1;i<30;i++) assertThat(order().status).isEqualTo(200);
        assertThat(order().status).isEqualTo(429);
        assertThat(send("offline"+booking,"payment.captured",capture())).isEqualTo(204);
        assertThat(state()).isEqualTo("CONFIRMED");
    }

    @Test void testKeysOnly(){
        for(String key:List.of("rzp_live_fixture","unknown","")){
            var config=new PaymentSettings(true,key,"fixture","fixture");
            assertThat(config.available).isFalse();
            org.assertj.core.api.Assertions.assertThatThrownBy(config::authorization).isInstanceOf(com.drivehub.identity.IdentityFailure.class);
        }
    }
    @Test void receiptAndSimulatedRefund()throws Exception{
        String pdf=url()+"/receipt";
        assertThat(call(buyer,get(pdf),null).status).isEqualTo(404);
        ready();send("receipt"+booking,"payment.captured",capture());
        assertThat(call(other,get(pdf),null).status).isEqualTo(404);
        var bytes=mvc.perform(get(pdf).header("Authorization","Bearer "+buyer.token)).andReturn().getResponse().getContentAsByteArray();
        try(var doc=org.apache.pdfbox.Loader.loadPDF(bytes)){
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc)).contains("NO REAL MONEY","INR 250.00",payment);
        }
        var reason=Map.of("reason","Travel plans changed");
        assertThat(call(other,post(url()+"/refund"),reason).status).isEqualTo(409);
        assertThat(call(buyer,post(url()+"/refund"),reason).status).isEqualTo(204);
        assertThat(call(buyer,post(url()+"/refund"),reason).status).isEqualTo(409);
        long id=num("SELECT id FROM payment_cases WHERE case_key=?","refund:"+payment);
        var admin=actor("ADMIN");
        String path="/api/v1/admin/refunds/"+id;
        var approve=Map.of("stage","APPROVED","note","Valid cancellation");
        var results=race(2,i->()->call(admin,put(path),approve).status);
        assertThat(results).containsExactlyInAnyOrder(204,409);
        assertThat(num("SELECT refund_confirmed+0 FROM payment_cases WHERE id=?",id)).isZero();
        var complete=Map.of("stage","REFUNDED","note","Simulated completion");
        assertThat(call(admin,put(path),complete).status).isEqualTo(204);
        assertThat(call(admin,put(path),complete).status).isEqualTo(409);
        assertThat(call(vendor,get("/api/v1/vendor/dashboard"),null).body.path("counts").path("Net revenue").asLong()).isZero();
    }
    @Nested class Appointments {
        String requestFor(Actor customer)throws Exception{
            String ref=UUID.randomUUID().toString();
            var data=Map.of("reference",ref,"vendorId",num("SELECT id FROM vendors WHERE owner_user_id=?",vendor.id),
                "make","Tata","model","Punch","preferred",LocalDate.now().plusDays(2),"description","Check the air conditioning");
            for(int i=0;i<2;i++)assertThat(call(customer,post("/api/v1/me/requests"),data).status).isEqualTo(201);
            return ref;
        }
        void offer(String ref,long slot)throws Exception{
            var body=Map.of("version",1,"service","AC inspection","minutes",30,"labour",20000,"parts",5000,
                "slots",List.of(slot),"expires",Instant.now().plusSeconds(3600));
            String url="/api/v1/vendor/requests/"+ref+"/quote";
            assertThat(call(garage("APPROVED"),put(url),body).status).isEqualTo(404);
            assertThat(call(vendor,put(url),body).status).isEqualTo(204);
            assertThat(num("SELECT COUNT(*) FROM notifications WHERE event_key=?","quote:"+ref+":1")).isOne();
        }
        Response accept(Actor who,String ref,long slot)throws Exception{
            return call(who,post("/api/v1/me/requests/"+ref+"/decision"),Map.of("version",2,"action","ACCEPT","slot",slot));
        }
        @Test void customCapture()throws Exception{
            long slot=slot(vendor);
            String ref=requestFor(buyer);
            offer(ref,slot);
            assertThat(accept(other,ref,slot).status).isEqualTo(404);
            assertThat(call(buyer,post("/api/v1/me/requests/"+ref+"/decision"),
                Map.of("version",2,"action","ACCEPT","slot",slot,"amount",1)).status).isEqualTo(400);
            var result=accept(buyer,ref,slot);
            assertThat(result.status).isEqualTo(200);
            booking=result.body.path("bookingId").asLong();
            assertThat(accept(buyer,ref,slot).body.path("bookingId").asLong()).isEqualTo(booking);
            ready();send("custom"+booking,"payment.captured",capture());
            assertThat(state()).isEqualTo("CONFIRMED");
            assertThat(call(buyer,get("/api/v1/me/requests?reference="+ref),null).body.get(0).path("status").asText()).isEqualTo("BOOKED");
            var messages=org.mockito.ArgumentCaptor.forClass(org.springframework.mail.javamail.MimeMessagePreparator.class);
            verify(mail,timeout(5000).times(3)).send(messages.capture());
            var subjects=new ArrayList<String>();
            for(var prepare:messages.getAllValues()){
                var message=new jakarta.mail.internet.MimeMessage(jakarta.mail.Session.getInstance(new Properties()));
                prepare.prepare(message);
                String subject=message.getSubject();
                subjects.add(subject);
                long recipient=subject.endsWith("Account update") ? vendor.id : buyer.id;
                String address=db.queryForObject("SELECT email_normalized FROM users WHERE id=?",String.class,recipient);
                assertThat(message.getAllRecipients()).hasSize(1);
                assertThat(message.getAllRecipients()[0].toString()).isEqualTo(address);
                String plain=((jakarta.mail.Multipart)message.getContent()).getBodyPart(0).getContent().toString();
                if(subject.endsWith("quotation is ready"))assertThat(plain).contains("INR 250.00","/me/requests?ref="+ref);
                if(subject.endsWith("confirmed"))assertThat(plain).contains("Booking #"+booking,"Test Mode","INR 250.00","No real money");
            }
            assertThat(subjects).containsExactlyInAnyOrder("DriveHub – Account update",
                    "DriveHub – Your service quotation is ready","DriveHub – Service appointment confirmed");
        }
        @Test void quoteContentionAndExpiry()throws Exception{
            long slot=slot(vendor);
            String first=requestFor(buyer),second=requestFor(other);
            offer(first,slot);offer(second,slot);
            assertThat(race(2,i->()->(i==0?accept(buyer,first,slot):accept(other,second,slot)).status)).containsExactlyInAnyOrder(200,409);
            db.update("UPDATE bookings SET created_at=UTC_TIMESTAMP()-INTERVAL 16 MINUTE,expires_at=UTC_TIMESTAMP()-INTERVAL 1 MINUTE WHERE slot_id=?",slot);
            assertThat(num("SELECT COUNT(*) FROM service_requests WHERE booking_id IS NOT NULL AND ref IN (?,?)",first,second)).isOne();
            var winner=db.queryForObject("SELECT ref FROM service_requests WHERE booking_id IS NOT NULL AND ref IN (?,?)",String.class,first,second);
            assertThat(call(vendor,get("/api/v1/vendor/requests?reference="+winner),null).body.get(0).path("status").asText()).isEqualTo("EXPIRED");
        }
        @Test void quoteDeadlineAndReject()throws Exception{
            long slot=slot(vendor);String ref=requestFor(buyer);offer(ref,slot);
            db.update("UPDATE service_requests SET expires=UTC_TIMESTAMP() WHERE ref=?",ref);
            assertThat(accept(buyer,ref,slot).status).isEqualTo(409);
            var next=requestFor(buyer);
            assertThat(call(vendor,post("/api/v1/vendor/requests/"+next+"/decision"),
                Map.of("action","REJECT","reason","Parts unavailable","version",1)).status).isEqualTo(200);
            assertThat(accept(buyer,next,slot).status).isEqualTo(409);
        }

        static final String SERVICES="/api/v1/vendor/services", SLOTS="/api/v1/vendor/service-slots";
        final Instant start=Instant.now().plus(Duration.ofDays(3)).truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        Map<String,Object> input(boolean active) {
            return Map.of("name","Detail wash","location","Bay 1","category","CAR_WASH","description","Exterior wash",
                    "durationMinutes",30,"priceMinor",25000,"active",active);
        }
        long service(Actor owner) throws Exception {
            var r=call(owner,post(SERVICES),input(true));
            assertThat(r.status).isEqualTo(201);
            return r.body.path("id").asLong();
        }
        Actor garage(String status) {
            var owner=actor("VENDOR");
            db.update("INSERT INTO vendors(owner_user_id,business_name,city,approval_status) VALUES (?,'Workshop','Pune',?)",owner.id,status);
            return owner;
        }
        Response publish(Actor owner,long id,Instant at) throws Exception {
            return call(owner,post(SLOTS),Map.of("serviceId",id,"startsAt",at));
        }
        long slot(Actor owner) throws Exception {
            var r=publish(owner,service(owner),start);
            assertThat(r.status).isEqualTo(201);
            return r.body.path("id").asLong();
        }
        Response reserve(Actor who,long slot,String key) throws Exception {
            return call(who,post("/api/v1/me/bookings/services").header("Idempotency-Key",key),Map.of("slotId",slot));
        }
        long book(Actor who,long slot) throws Exception {
            var r=reserve(who,slot,UUID.randomUUID().toString());
            assertThat(r.status).isEqualTo(201);
            return r.body.path("id").asLong();
        }
        @Test void publishedServiceCountExcludesRevokedVendors() throws Exception {
            Actor admin = actor("ADMIN");
            String path = "/api/v1/admin/dashboard";
            long id = service(vendor);
            long published = call(admin,get(path),null).body.path("counts").path("Published services").asLong();
            assertThat(published).isPositive();
            db.update("DELETE FROM user_roles WHERE user_id=? AND role='VENDOR'", vendor.id);
            assertThat(call(null,get("/api/v1/services/"+id),null).status).isEqualTo(404);
            var report = call(admin,get(path),null);
            assertThat(report.status).isEqualTo(200);
            assertThat(report.body.path("counts").path("Published services").asLong()).isEqualTo(published - 1);
        }

        @Test void eligibilityOwnershipAndSchedule() throws Exception {
            assertThat(call(garage("PENDING"),post(SERVICES),input(true)).status).isEqualTo(403);
            long id=service(vendor);
            var otherOwner=garage("APPROVED");
            assertThat(call(otherOwner,put(SERVICES+"/"+id),input(false)).status).isEqualTo(404);
            assertThat(publish(otherOwner,id,start).status).isEqualTo(404);
            assertThat(publish(vendor,id,Instant.EPOCH).status).isEqualTo(400);
            assertThat(publish(vendor,id,start.plusSeconds(1)).status).isEqualTo(400);
            var a=publish(vendor,id,start);
            assertThat(a.status).isEqualTo(201);
            assertThat(publish(vendor,id,start.plusSeconds(1800)).status).isEqualTo(201);
            assertThat(call(otherOwner,put(SLOTS+"/"+a.body.path("id").asText()+"/block"),null).status).isEqualTo(404);
            String path="/api/v1/services/"+id;
            assertThat(call(null,get(path),null).status).isEqualTo(200);
            assertThat(call(null,get("/api/v1/services?city=Pune&category=CAR_WASH&size=1"),null).body.path("items").get(0).path("id").asLong()).isEqualTo(id);
            assertThat(call(null,get("/api/v1/service-slots?serviceId="+id),null).body.path("totalElements").asInt()).isEqualTo(2);
            assertThat(call(vendor,put(SERVICES+"/"+id),input(false)).status).isEqualTo(200);
            assertThat(call(null,get(path),null).status).isEqualTo(404);
            assertThat(reserve(buyer,a.body.path("id").asLong(),"inactive").status).isEqualTo(409);
        }
        @Test void overlappingPublicationAndLegacyOverlappingHolds() throws Exception {
            long a=service(vendor), b=service(vendor);
            assertThat(race(2,i->()->publish(vendor,i==0?a:b,start.plusSeconds(i*60)).status)).containsExactlyInAnyOrder(201,409);
            // Simulate an imported interval bypassing publication checks.
            db.update("""
                    INSERT INTO service_slots(vendor_id,service_id,label,location,starts_at,ends_at,price_minor,offered)
                    SELECT vendor_id,IF(service_id=?, ?, ?),label,location,starts_at,ends_at,price_minor,TRUE FROM service_slots WHERE service_id IN (?,?)
                    """,a,b,a,a,b);
            long x=num("SELECT id FROM service_slots WHERE service_id=?",a),y=num("SELECT id FROM service_slots WHERE service_id=?",b);
            assertThat(race(2,i->()->reserve(i==0?buyer:other,i==0?x:y,"overlap").status)).containsExactlyInAnyOrder(201,409);
            book(buyer,slot(garage("APPROVED")));
        }
        @Test void fiftyCustomersOneBay() throws Exception {
            long slot=slot(vendor);
            var buyers=new ArrayList<Actor>();
            for(int i=0;i<50;i++) buyers.add(actor("CUSTOMER"));
            var results=race(50,i->()->reserve(buyers.get(i),slot,"stress").status);
            long active=num("SELECT COUNT(*) FROM bookings WHERE slot_id=? AND status IN ('PENDING','CONFIRMED')",slot);
            long claims=num("SELECT COUNT(*) FROM slot_claims WHERE slot_id=?",slot);
            long orphan=num("SELECT COUNT(*) FROM slot_claims c LEFT JOIN bookings b ON b.id=c.booking_id AND b.slot_id=c.slot_id AND b.status IN ('PENDING','CONFIRMED') WHERE c.slot_id=? AND b.id IS NULL",slot);
            System.out.printf("SERVICE STRESS 201=%d 409=%d active=%d claims=%d orphan=%d%n",Collections.frequency(results,201),Collections.frequency(results,409),active,claims,orphan);
            assertThat(Collections.frequency(results,201)).isOne();
            assertThat(Collections.frequency(results,409)).isEqualTo(49);
            assertThat(active).isOne();assertThat(claims).isOne();assertThat(orphan).isZero();
        }
        @Test void blockVersusReservation() throws Exception {
            long slot=slot(vendor);
            var results=race(2,i->()->i==0?reserve(buyer,slot,"race").status:call(vendor,put(SLOTS+"/"+slot+"/block"),null).status);
            assertThat(results).isIn(List.of(201,409),List.of(409,204));
            assertThat(num("SELECT COUNT(*) FROM slot_claims WHERE slot_id=?",slot)).isEqualTo(results.getFirst()==201?1:0);
        }
        @Test void snapshotReplayCaptureAndCompletion() throws Exception {
            long slot=slot(vendor);
            var result=reserve(buyer,slot,"key");
            booking=result.body.path("id").asLong();
            assertThat(result.status).isEqualTo(201);
            assertThat(reserve(buyer,slot,"key").status).isEqualTo(200);
            assertThat(reserve(buyer,slot+1,"key").status).isEqualTo(409);
            assertThat(call(vendor,put(SLOTS+"/"+slot+"/block"),null).status).isEqualTo(409);
            db.update("UPDATE maintenance_services SET name='Changed',price_minor=900 WHERE id=(SELECT service_id FROM service_slots WHERE id=?)",slot);
            var snapshot=call(buyer,get(url()),null).body;
            assertThat(snapshot.path("totalMinor").asLong()).isEqualTo(25000);
            assertThat(snapshot.path("service").asText()).isEqualTo("Detail wash");
            ready();
            for(int i=0;i<2;i++) assertThat(send("svc"+booking,"payment.captured",capture())).isEqualTo(204);
            assertThat(state()).isEqualTo("CONFIRMED");
            assertThat(num("SELECT COUNT(*) FROM payments WHERE provider_payment_id=? AND applied_order_id IS NOT NULL",payment)).isOne();
            String end="/api/v1/vendor/bookings/"+booking+"/completion";
            assertThat(call(buyer,put(end),null).status).isEqualTo(403);
            assertThat(call(garage("APPROVED"),put(end),null).status).isEqualTo(404);
            assertThat(call(vendor,put(end),null).status).isEqualTo(409);
            db.update("UPDATE bookings SET starts_at=UTC_TIMESTAMP()-INTERVAL 1 HOUR,ends_at=UTC_TIMESTAMP()-INTERVAL 30 MINUTE WHERE id=?",booking);
            assertThat(call(vendor,put(end),null).status).isEqualTo(200);
            assertThat(state()).isEqualTo("COMPLETED");
            assertThat(num("SELECT COUNT(*) FROM slot_claims WHERE slot_id=?",slot)).isZero();
        }
        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(booleans={true,false})
        void lateCaptureProtectsReplacement(boolean expire) throws Exception {
            long slot=slot(vendor);
            booking=book(buyer,slot);ready();
            if(expire) db.update("UPDATE bookings SET created_at=UTC_TIMESTAMP(6)-INTERVAL 15 MINUTE,expires_at=UTC_TIMESTAMP(6) WHERE id=?",booking);
            else assertThat(call(buyer,put(url()+"/cancellation"),null).status).isEqualTo(200);
            long replacement=book(other,slot);
            assertThat(send("lateService"+booking,"payment.captured",capture())).isEqualTo(204);
            assertThat(state()).isEqualTo(expire?"EXPIRED":"CANCELLED");
            assertThat(num("SELECT booking_id FROM slot_claims WHERE slot_id=?",slot)).isEqualTo(replacement);
            assertThat(num("SELECT COUNT(*) FROM payment_cases c JOIN payment_orders o ON o.id=c.order_id WHERE o.booking_id=? AND c.state='OPEN'",booking)).isOne();
        }
    }
    @Test void concurrentOrderCreationAndOwnership() throws Exception {
        assertThat(call(other,post(url()+"/payment-order"),null).status).isEqualTo(404);
        assertThat(call(vendor,post(url()+"/payment-order"),null).status).isEqualTo(403);
        var results=race(10,i->()->order().status);
        assertThat(results).allMatch(x->Set.of(200,201,202).contains(x));
        assertThat(results.stream().filter(x->x==201).count()).isOne();
        var replay=order();
        assertThat(replay.status).isEqualTo(200);assertThat(replay.body.path("amountMinor").asLong()).isEqualTo(25000);
        assertThat(replay.body.path("providerOrderId").asText()).isEqualTo(provider);
        verify(gateway,times(1)).create(anyString(),eq(25000L));
        assertThat(call(other,get("/api/v1/admin/payments"),null).status).isEqualTo(403);
    }

    @Test void uncertainCreateRecoveryAndMissedCallback() throws Exception {
        when(gateway.create(anyString(),anyLong())).thenThrow(new PaymentGateway.Unavailable());
        assertThat(order().status).isEqualTo(202);assertThat(order().status).isEqualTo(202);
        String receipt=db.queryForObject("SELECT receipt FROM payment_orders WHERE booking_id=?",String.class,booking);
        when(gateway.byReceipt(receipt)).thenReturn(List.of(new PaymentGateway.Order(provider,receipt,25000,"INR")));
        when(gateway.payments(provider)).thenReturn(List.of(capture()));
        db.update("UPDATE payment_orders SET next_check_at=UTC_TIMESTAMP(6) WHERE booking_id=?",booking);
        recovery.recover(booking);
        assertThat(state()).isEqualTo("CONFIRMED");
        verify(gateway,times(1)).create(eq(receipt),eq(25000L));
    }

    @Test void signedNonStringFieldsCannotEnterInbox() throws Exception {
        ready();
        String event = "wrongType" + booking;
        byte[] invalidEvent = json.writeValueAsBytes(Map.of("event", true));
        assertThat(webhook(event, invalidEvent, sign(WEBHOOK, invalidEvent))).isEqualTo(400);
        var entity = Map.of("id", payment, "order_id", provider, "amount", 25000,
                "currency", "INR", "captured", true, "status", true);
        byte[] invalidStatus = json.writeValueAsBytes(Map.of("event", "payment.captured",
                "payload", Map.of("payment", Map.of("entity", entity))));
        assertThat(webhook(event, invalidStatus, sign(WEBHOOK, invalidStatus))).isEqualTo(400);
        assertThat(num("SELECT COUNT(*) FROM webhook_inbox WHERE event_id=?", event)).isZero();
        assertThat(state()).isEqualTo("PENDING");
    }

    @Test void signedMalformedJsonCannotEnterInbox() throws Exception {
        byte[] malformed="{".getBytes(StandardCharsets.UTF_8);
        String event="malformed"+booking;
        assertThat(webhook(event,malformed,sign(WEBHOOK,malformed))).isEqualTo(400);
        assertThat(num("SELECT COUNT(*) FROM webhook_inbox WHERE event_id=?",event)).isZero();
    }
    @Test void signaturesBindingsAndUncapturedLookup() throws Exception {
        ready();
        var bytes=payload("payment.captured",capture());
        assertThat(webhook("unsigned",bytes,null)).isEqualTo(401);
        assertThat(webhook("altered",(" "+new String(bytes,StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8),sign(WEBHOOK,bytes))).isEqualTo(401);
        assertThat(webhook("large",new byte[65537],"bad")).isEqualTo(413);
        assertThat(callback(other,provider,checkoutSign()).status).isEqualTo(404);
        assertThat(callback(buyer,provider,"bad").status).isEqualTo(401);
        assertThat(callback(buyer,"order_wrong",checkoutSign()).status).isEqualTo(400);
        var auth=new PaymentGateway.Evidence(payment,provider,25000,"INR","authorized",false);
        when(gateway.payment(payment)).thenReturn(auth);
        assertThat(callback(buyer,provider,checkoutSign()).body.path("disposition").asText()).isEqualTo("IGNORED");
        assertThat(send("authorized"+booking,"payment.authorized",auth)).isEqualTo(204);
        when(gateway.payment(payment)).thenReturn(new PaymentGateway.Evidence(payment,"order_wrong",25000,"INR","captured",true));
        assertThat(callback(buyer,provider,checkoutSign()).status).isEqualTo(400);
        assertThat(state()).isEqualTo("PENDING");
    }

    @Test void incorrectAmountsCurrencyAndUnknownOrderGoToReview() throws Exception {
        ready();
        for(var e:List.of(new PaymentGateway.Evidence(payment+"a",provider,25001,"INR","captured",true),
                new PaymentGateway.Evidence(payment+"b",provider,25000,"USD","captured",true))) {
            assertThat(send("evt"+e.id(),"payment.captured",e)).isEqualTo(204);
        }
        assertThat(state()).isEqualTo("PENDING");
        assertThat(num("SELECT COUNT(*) FROM payment_cases c JOIN payment_orders o ON o.id=c.order_id WHERE o.booking_id=?",booking)).isEqualTo(2);
        var unknown=new PaymentGateway.Evidence(payment+"u","order_Unmapped",25000,"INR","captured",true);
        assertThat(send("unknown"+booking,"payment.captured",unknown)).isEqualTo(204);
        assertThat(num("SELECT COUNT(*) FROM payment_cases WHERE event_id=? AND state='OPEN'","unknown"+booking)).isOne();
    }

    @Test void fiftyConcurrentDeliveries() throws Exception {
        ready();
        byte[] bytes=payload("payment.captured",capture());String sig=sign(WEBHOOK,bytes),event="repeat"+booking;
        var responses=race(50,i->()->webhook(event,bytes,sig));
        long ack=responses.stream().filter(s->s==204).count();
        long effects=num("SELECT COUNT(*) FROM payments p JOIN payment_orders o ON o.id=p.applied_order_id WHERE o.booking_id=?",booking);
        long rows=num("SELECT COUNT(*) FROM payments WHERE provider_payment_id=?",payment);
        long notices=num("SELECT COUNT(*) FROM notifications WHERE booking_id=? AND booking_status='CONFIRMED'",booking);
        long claims=num("SELECT COUNT(*) FROM car_days WHERE booking_id=?",booking);
        long unique=num("SELECT COUNT(DISTINCT rental_date) FROM car_days WHERE booking_id=?",booking);
        long inbox=num("SELECT COUNT(*) FROM webhook_inbox WHERE event_id=? AND state='PROCESSED'",event);
        System.out.printf("WEBHOOK_STRESS attempts=50 ack=%d unexpected=%d effects=%d payments=%d confirmedNotices=%d claims=%d duplicateDays=%d inbox=%d%n",
                ack,50-ack,effects,rows,notices,claims,claims-unique,inbox);
        assertThat(ack).isEqualTo(50);assertThat(effects).isOne();assertThat(rows).isOne();assertThat(notices).isOne();
        assertThat(claims).isEqualTo(2);assertThat(unique).isEqualTo(2);assertThat(inbox).isOne();assertThat(state()).isEqualTo("CONFIRMED");
    }

    @Test void webhookAndCheckoutRaceThenFailureAndSecondCapture() throws Exception {
        ready();when(gateway.payment(payment)).thenReturn(capture());
        var result=race(9,i->()->i==0?callback(buyer,provider,checkoutSign()).status:send("distinct"+booking+"-"+i,"payment.captured",capture()));
        assertThat(result).containsOnly(200,204);
        assertThat(send("failed"+booking,"payment.failed",new PaymentGateway.Evidence(payment,provider,25000,"INR","failed",false))).isEqualTo(204);
        assertThat(send("second"+booking,"payment.captured",new PaymentGateway.Evidence(payment+"other",provider,25000,"INR","captured",true))).isEqualTo(204);
        assertThat(state()).isEqualTo("CONFIRMED");
        assertThat(num("SELECT COUNT(*) FROM payments WHERE provider_payment_id=? AND applied_order_id IS NOT NULL AND provider_status='captured'",payment)).isOne();
        assertThat(num("SELECT COUNT(*) FROM payment_cases WHERE reason='SECOND_CAPTURE' AND event_id=?","second"+booking)).isOne();
        assertThat(call(other,get("/api/v1/me/payments").param("bookingId",""+booking),null).body).isEmpty();
        assertThat(call(vendor,get("/api/v1/vendor/bookings/"+booking),null).body.path("paymentStatus").asText()).isEqualTo("UNDER_REVIEW");
    }

    @Test void cancellationAndCaptureRacePreservesReplacement() throws Exception {
        ready();
        var r=race(2,i->()->i==0?call(buyer,put(url()+"/cancellation"),null).status:send("race"+booking,"payment.captured",capture()));
        assertThat(r).containsExactlyInAnyOrder(200,204);
        assertThat(state()).isEqualTo("CANCELLED");
        long replacement=hold(other);
        assertThat(send("late"+booking,"payment.captured",capture())).isEqualTo(204);
        assertThat(num("SELECT COUNT(*) FROM car_days WHERE booking_id=?",replacement)).isEqualTo(2);
        assertThat(num("SELECT COUNT(*) FROM payment_cases WHERE case_key=?","refund:"+payment)).isOne();
    }

    @Test void paidCancellationCreatesOneManualReview() throws Exception {
        ready();send("paid"+booking,"payment.captured",capture());
        for(int n=0;n<2;n++) assertThat(call(buyer,put(url()+"/cancellation"),null).status).isEqualTo(200);
        assertThat(num("SELECT COUNT(*) FROM payment_cases WHERE case_key=? AND reason='PAID_CANCELLATION'","refund:"+payment)).isOne();
        assertThat(num("SELECT COUNT(*) FROM payments WHERE provider_payment_id=? AND applied_order_id IS NOT NULL",payment)).isOne();
    }

    @Test void exactExpiryAndWorkerRaceNeverResurrectHold() throws Exception {
        ready();
        var tx=new TransactionTemplate(manager);
        tx.executeWithoutResult(status->{
            db.execute("SET timestamp=1800000000");
            try {
                db.update("UPDATE bookings SET created_at=UTC_TIMESTAMP(6)-INTERVAL 15 MINUTE,expires_at=UTC_TIMESTAMP(6) WHERE id=?",booking);
                assertThat(ledger.observe(capture(),null,"lookup")).isEqualTo("REVIEW");
            } finally {db.execute("SET timestamp=DEFAULT");}
        });
        assertThat(state()).isEqualTo("EXPIRED");
        long replacement=hold(other);
        byte[] bytes=payload("payment.captured",capture());
        race(2,i->()->{
            if(i==0) tx.executeWithoutResult(status->rentals.lockForCapture(booking));
            else assertThat(webhook("expiry"+booking,bytes,sign(WEBHOOK,bytes))).isEqualTo(204);
            return 1;
        });
        assertThat(num("SELECT COUNT(*) FROM car_days WHERE booking_id=?",replacement)).isEqualTo(2);
    }

    @Test void deferredCaptureSurvivesDuplicateDeliveriesAndLaterOrderMapping() throws Exception {
        when(gateway.create(anyString(),anyLong())).thenThrow(new PaymentGateway.Unavailable());
        assertThat(order().status).isEqualTo(202);
        String event="early"+booking;
        byte[] body=payload("payment.captured",capture());
        for(int i=0;i<3;i++) assertThat(webhook(event,body,sign(WEBHOOK,body))).isEqualTo(204);
        assertThat(num("SELECT retry_count FROM webhook_inbox WHERE event_id=?",event)).isOne();
        assertThat(state()).isEqualTo("PENDING");
        String receipt=db.queryForObject("SELECT receipt FROM payment_orders WHERE booking_id=?",String.class,booking);
        when(gateway.byReceipt(receipt)).thenReturn(List.of(new PaymentGateway.Order(provider,receipt,25000,"INR")));
        when(gateway.payments(provider)).thenReturn(List.of());
        db.update("UPDATE payment_orders SET next_check_at=UTC_TIMESTAMP(6) WHERE booking_id=?",booking);
        recovery.recover(booking);
        db.update("UPDATE webhook_inbox SET state='REVIEW',retry_count=25,next_attempt_at=NULL WHERE event_id=?",event);
        recovery.sweep();
        assertThat(state()).isEqualTo("CONFIRMED");
        byte[] changed=payload("payment.failed",new PaymentGateway.Evidence(payment,provider,25000,"INR","failed",false));
        assertThat(webhook(event,changed,sign(WEBHOOK,changed))).isEqualTo(204);
        assertThat(num("SELECT COUNT(*) FROM payment_cases WHERE case_key=? AND state='OPEN'","digest:"+event)).isOne();
        assertThat(num("SELECT COUNT(*) FROM payment_cases WHERE case_key=? AND state='RESOLVED'","unmatched:"+event)).isOne();
    }

    @Test void expiryWorkerContendsWithCaptureAfterDeadline() throws Exception {
        ready();
        db.update("UPDATE bookings SET created_at=UTC_TIMESTAMP(6)-INTERVAL 16 MINUTE,expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 MINUTE WHERE id=?",booking);
        var tx=new TransactionTemplate(manager);
        var results=race(2,i->()->{
            if(i==0){tx.executeWithoutResult(s->{db.queryForObject("SELECT id FROM cars WHERE id=? FOR UPDATE",Long.class,car);rentals.settleDueForLockedCar(car);});return 200;}
            return send("expired"+booking,"payment.captured",capture());
        });
        assertThat(results).containsExactlyInAnyOrder(200,204);
        assertThat(state()).isEqualTo("EXPIRED");
        assertThat(num("SELECT COUNT(*) FROM payments WHERE provider_payment_id=? AND applied_order_id IS NULL",payment)).isOne();
        assertThat(num("SELECT COUNT(*) FROM car_days WHERE booking_id=?",booking)).isZero();
    }

    @Test void disabledOrLiveSettingsCannotAuthorizeProviderCalls() {
        for(var settings:List.of(new PaymentSettings(true,"rzp_live_example","x","y"),new PaymentSettings(true,"","",""),
                new PaymentSettings(false,"rzp_test_example","x","y"))) {
            assertThatThrownBy(settings::authorization).isInstanceOf(com.drivehub.identity.IdentityFailure.class);
        }
    }

    @Test void storageFailureRollsBackFinancialTransitionAndCanRetry() throws Exception {
        ready();String event="rollback"+booking;
        db.execute("CREATE TRIGGER stop_notice BEFORE INSERT ON notifications FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture'");
        try {
            assertThat(send(event,"payment.captured",capture())).isGreaterThanOrEqualTo(500);
            assertThat(state()).isEqualTo("PENDING");
            verifyNoInteractions(mail);
            assertThat(num("SELECT COUNT(*) FROM payments WHERE provider_payment_id=?",payment)).isZero();
            assertThat(num("SELECT COUNT(*) FROM webhook_inbox WHERE event_id=?",event)).isZero();
        } finally {db.execute("DROP TRIGGER stop_notice");}
        assertThat(send(event,"payment.captured",capture())).isEqualTo(204);
        assertThat(state()).isEqualTo("CONFIRMED");
    }
}
