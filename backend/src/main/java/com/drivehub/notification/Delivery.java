package com.drivehub.notification;

import java.time.Instant;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@EnableAsync
public class Delivery {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(Delivery.class);
    private final ApplicationEventPublisher events;
    private final JdbcTemplate db;
    private final JavaMailSender sender;
    private final MailQuota quota;
    private final String from, name, origin, support, allowed;

    public Delivery(ApplicationEventPublisher events, JdbcTemplate db, JavaMailSender sender, MailQuota quota,
                    @Value("${MAIL_FROM:noreply@drivehub.invalid}") String from,
                    @Value("${MAIL_FROM_NAME:DriveHub}") String name,
                    @Value("${FRONTEND_URL:http://127.0.0.1:5173}") String origin,
                    @Value("${SUPPORT_EMAIL:kamalraj3106@gmail.com}") String support,
                    @Value("${MAIL_ALLOWED_RECIPIENT:}") String allowed) {
        var uri=java.net.URI.create(origin);
        if(uri.getHost()==null || uri.getUserInfo()!=null || !uri.getRawAuthority().equals(origin.substring(origin.indexOf("://")+3))
                || !("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme()) &&
                    java.util.Set.of("127.0.0.1","localhost").contains(uri.getHost()))))
            throw new IllegalArgumentException("Configure an HTTPS frontend origin or loopback URL");
        this.events=events; this.db=db; this.sender=sender; this.quota=quota;
        this.from=from.isBlank() ? "noreply@drivehub.invalid" : from;
        this.name=name; this.origin=origin; this.support=support; this.allowed=allowed.strip();
    }

    // Deliberately avoid a generated toString on events containing secrets.
    static final class Letter {
        final Long actor=MailQuota.actor();
        final String peer=MailQuota.peer();
        final String email,title,message,code,link,guidance;
        Letter(String email,String title,String message,String code,String link,String guidance) {
            this.email=email; this.title=title; this.message=message;
            this.code=code; this.link=link; this.guidance=guidance;
        }
    }

    public void challenge(String email,boolean verification,String value,int minutes) {
        String guidance="Never share this " + (verification ? "code" : "link")
                + ". If you did not request this, ignore the email.";
        events.publishEvent(verification
                ? new Letter(email,"Verify your email address","Enter this code in DriveHub within " + minutes + " minutes.",value,null,guidance)
                : new Letter(email,"Reset your password","This one-time reset link expires in " + minutes + " minutes.",
                        null,origin+"/reset-password#"+value,guidance));
    }

    public void notify(long user,String key,String message,String destination) {
        notify(user,key,message,destination,message);
    }

    public void notify(long user,String key,String message,String destination,String mailBody) {
        db.update("INSERT INTO notifications(recipient_user_id,event_key,message,destination,created_at) VALUES(?,?,?,?,UTC_TIMESTAMP(6))",
                user,key,message,destination);
        String email=db.queryForObject("SELECT email_normalized FROM users WHERE id=?",String.class,user);
        String title = switch (key.split(":",2)[0]) {
            case "quote" -> "Your service quotation is ready";
            case "vendor" -> "Vendor application decision";
            case "security" -> message.split(" · ",2)[0];
            default -> "Account update";
        };
        events.publishEvent(new Letter(email,title,mailBody,null,origin+destination,"Sign in to review this update."));
    }

    public void security(long user,String event) {
        notify(user,"security:"+java.util.UUID.randomUUID(),event+" · "+Instant.now()+
            ". If this was not you, contact "+support+" immediately.","/security");
    }

    public void booking(long id,boolean confirmed) {
        db.query("""
                SELECT u.email_normalized,b.kind,b.total_minor FROM bookings b
                JOIN users u ON u.id=b.customer_id WHERE b.id=?
                """,(org.springframework.jdbc.core.RowCallbackHandler) r -> {
            String kind = "RENTAL".equals(r.getString(2)) ? "Rental" : "Service appointment";
            String title = kind + (confirmed ? " confirmed" : " cancelled");
            String body = title + " · Booking #" + id + ". " + (confirmed
                    ? "Your Razorpay Test Mode payment of INR " + java.math.BigDecimal.valueOf(r.getLong(3),2)
                        + " was verified. No real money was transferred."
                    : "The reservation was released. Any applicable refund is a simulation.");
            events.publishEvent(new Letter(r.getString(1),title,body,null,origin+"/me/bookings/"+id,
                    "Open your booking for details. DriveHub uses Test Mode only."));
        },id);
    }

    @Async
    @TransactionalEventListener
    public void deliver(Letter letter) {
        if (!allowed.isEmpty() && !allowed.equalsIgnoreCase(letter.email)) return;
        try {
            if(!quota.permit(letter.email,letter.peer,letter.actor)){
                LOG.warn("Outbound mail suppressed by recipient policy or quota");
                return;
            }
            sender.send(MailTemplates.prepare(letter,from,name,support));
            LOG.info("SMTP accepted [{}]",letter.title);
        } catch (MailAuthenticationException failure) {
            LOG.warn("SMTP authentication failed");
        } catch (RuntimeException failure) {
            LOG.warn("Mail delivery failed. Check SMTP connectivity, sender and TLS settings.");
        }
    }
}
