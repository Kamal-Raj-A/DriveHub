package com.drivehub.payment;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.*;
import java.security.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
class WebhookInbox {
    private final JdbcTemplate db;
    private final PaymentSettings config;
    private final CaptureLedger ledger;
    private final ObjectMapper json;
    private final PaymentCases cases;
    WebhookInbox(JdbcTemplate db,PaymentSettings config,CaptureLedger ledger,ObjectMapper json,PaymentCases cases) {
        this.db=db;this.config=config;this.ledger=ledger;this.json=json;this.cases=cases;
    }
    void receive(String id,byte[] bytes,String signature) {
        config.verifyWebhook(bytes,signature);
        if(id==null || !id.matches("[A-Za-z0-9_.:-]{1,120}")) throw PaymentGateway.invalid();
        JsonNode body;
        try {body=json.readTree(bytes);} catch(JacksonException ex) {throw PaymentGateway.invalid();}
        if(body==null || !body.path("event").isString() || !body.path("event").asText("").matches("[a-z][a-z0-9_.]{0,79}")) throw PaymentGateway.invalid();
        String type=body.get("event").textValue();
        boolean supported=type.equals("payment.captured") || type.equals("payment.failed");
        var e=supported ? PaymentGateway.Evidence.parse(body.path("payload").path("payment").path("entity")) : null;
        byte[] digest;
        try {digest=MessageDigest.getInstance("SHA-256").digest(bytes);} catch(NoSuchAlgorithmException ex) {throw new IllegalStateException(ex);}
        db.update("""
                INSERT INTO webhook_inbox(event_id,body_digest,event_type,received_at,provider_order_id,provider_payment_id,
                    observed_amount_minor,observed_currency,provider_status,captured,state,next_attempt_at)
                VALUES (?,?,?,UTC_TIMESTAMP(6),?,?,?,?,?,?,?,UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE event_id=event_id
                """,id,digest,type,e==null?null:e.order(),e==null?null:e.id(),e==null?null:e.amount(),
                e==null?null:e.currency(),e==null?null:e.status(),e==null?null:e.captured(),supported?"NEW":"IGNORED");
        if(!MessageDigest.isEqual(digest,db.queryForObject("SELECT body_digest FROM webhook_inbox WHERE event_id=?",byte[].class,id))) {
            cases.open("digest:"+id,"EVENT_ID_DIGEST_CONFLICT",id,null,null);
            return;
        }
        // A duplicate delivery must not consume the worker's deferred retry budget.
        if("NEW".equals(db.queryForObject("SELECT state FROM webhook_inbox WHERE event_id=?",String.class,id))) process(id);
    }
    void resumeMapped(String id) {
        db.update("UPDATE webhook_inbox SET state='DEFERRED' WHERE event_id=? AND state='REVIEW'",id);
        process(id);
    }
    void process(String id) {
        var row=db.queryForMap("SELECT * FROM webhook_inbox WHERE event_id=? FOR UPDATE",id);
        String state=(String)row.get("state");
        if(!state.equals("NEW") && !state.equals("DEFERRED")) return;
        var evidence=new PaymentGateway.Evidence((String)row.get("provider_payment_id"),(String)row.get("provider_order_id"),
                ((Number)row.get("observed_amount_minor")).longValue(),(String)row.get("observed_currency"),
                (String)row.get("provider_status"),Boolean.TRUE.equals(row.get("captured")) || Integer.valueOf(1).equals(row.get("captured")));
        String decision=ledger.observe(evidence,id,(String)row.get("event_type"));
        boolean mapped=!decision.equals("DEFERRED");
        if(decision.equals("DEFERRED") && ((Number)row.get("retry_count")).intValue()>=24) decision="REVIEW";
        db.update("""
                UPDATE webhook_inbox SET state=?,retry_count=retry_count+1,
                    next_attempt_at=IF(?='DEFERRED',UTC_TIMESTAMP(6)+INTERVAL 1 MINUTE,NULL) WHERE event_id=?
                """,decision,decision,id);
        if(mapped)
            db.update("UPDATE payment_cases SET state='RESOLVED',resolved_at=UTC_TIMESTAMP(6),resolution='Matched provider order' WHERE case_key=? AND state='OPEN'","unmatched:"+id);
    }
}
