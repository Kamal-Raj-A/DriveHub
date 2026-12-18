package com.drivehub.notification;

import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.scheduling.annotation.*;

@Component
@EnableAsync
public class Delivery {
    private final ApplicationEventPublisher events;
    private final JdbcTemplate db;
    private final JavaMailSenderAdapter adapter;
    public Delivery(ApplicationEventPublisher events, JdbcTemplate db, JavaMailSenderAdapter adapter) {
        this.events=events; this.db=db; this.adapter=adapter;
    }
    public void mail(String email,String title,String text) {
        events.publishEvent(new Letter(email,title,text));
    }
    public void notify(long user,String key,String message,String destination) {
        db.update("INSERT INTO notifications(recipient_user_id,event_key,message,destination,created_at) VALUES(?,?,?,?,UTC_TIMESTAMP(6))",
                user,key,message,destination);
        String email=db.queryForObject("SELECT email_normalized FROM users WHERE id=?",String.class,user);
        mail(email,"DriveHub account update",message+"\n"+adapter.origin+destination);
    }
    public void security(long user,String event) {
        notify(user,"security:"+java.util.UUID.randomUUID(),event+" · "+Instant.now()+
            ". If this was not you, contact "+adapter.support+" immediately.","/security");
    }
    static final class Letter {
        final String email,title,text;
        Letter(String email,String title,String text){this.email=email;this.title=title;this.text=text;}
    }
    @Async @TransactionalEventListener
    public void deliver(Letter letter) {
        try { adapter.send(letter); }
        catch (RuntimeException failure) {
            org.slf4j.LoggerFactory.getLogger(Delivery.class).warn("Account mail delivery failed");
        }
    }
}

@Component
class JavaMailSenderAdapter {
    private final MailSender sender;
    private final String from;
    final String origin,support;
    JavaMailSenderAdapter(MailSender sender,@Value("${MAIL_FROM:noreply@drivehub.invalid}") String from,
            @Value("${FRONTEND_URL:http://127.0.0.1:5173}") String origin,
            @Value("${SUPPORT_EMAIL:kamalraj3106@gmail.com}") String support) {
        var uri=java.net.URI.create(origin);
        if(uri.getHost()==null || uri.getUserInfo()!=null || !uri.getRawAuthority().equals(origin.substring(origin.indexOf("://")+3))
                || !("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme()) &&
                    java.util.Set.of("127.0.0.1","localhost").contains(uri.getHost()))))
            throw new IllegalArgumentException("Configure an HTTPS frontend origin or loopback URL");
        this.origin=origin; this.sender=sender;this.from=from;this.support=support;
    }
    void send(Delivery.Letter letter) {
        SimpleMailMessage message=new SimpleMailMessage();
        message.setFrom(from); message.setTo(letter.email); message.setSubject(letter.title);
        message.setText(letter.text); sender.send(message);
    }
}
