package com.drivehub.payment;

import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
class PaymentRecovery {
    private final JdbcTemplate db;
    private final PaymentSettings config;
    private final OrderTransactions orders;
    private final PaymentGateway gateway;
    private final CaptureLedger ledger;
    private final WebhookInbox inbox;
    PaymentRecovery(JdbcTemplate db,PaymentSettings config,OrderTransactions orders,PaymentGateway gateway,CaptureLedger ledger,WebhookInbox inbox) {
        this.db=db;this.config=config;this.orders=orders;this.gateway=gateway;this.ledger=ledger;this.inbox=inbox;
    }
    @Scheduled(fixedDelayString="${drivehub.payments.sweep-ms:30000}",initialDelayString="${drivehub.payments.sweep-ms:30000}")
    void sweep() {
        if(!config.available) return;
        // A mapping can arrive after the inbox retry budget has been exhausted.
        for(String id:db.queryForList("""
                SELECT w.event_id FROM payment_cases c JOIN webhook_inbox w ON w.event_id=c.event_id
                JOIN payment_orders o ON o.provider_order_id=w.provider_order_id
                WHERE c.reason='UNKNOWN_PROVIDER_ORDER' AND c.state='OPEN' AND w.state IN ('DEFERRED','REVIEW')
                ORDER BY c.id LIMIT 20
                """,String.class)) safely(()->inbox.resumeMapped(id));
        for(String id:db.queryForList("SELECT event_id FROM webhook_inbox WHERE state IN ('NEW','DEFERRED') AND next_attempt_at<=UTC_TIMESTAMP(6) ORDER BY next_attempt_at LIMIT 20",String.class))
            safely(()->inbox.process(id));
        for(long id:db.queryForList("SELECT booking_id FROM payment_orders WHERE next_check_at<=UTC_TIMESTAMP(6) ORDER BY next_check_at,id LIMIT 10",Long.class))
            safely(()->recover(id));
    }
    private void safely(Runnable action) {
        try {action.run();} catch(RuntimeException ex) {
            LoggerFactory.getLogger(PaymentRecovery.class).warn("Payment recovery deferred ({})",ex.getClass().getSimpleName());
        }
    }
    void recover(long booking) {
        // Claim a bounded poll slot before any remote GET. A crashed poll becomes eligible again.
        if(db.update("""
                UPDATE payment_orders SET check_count=check_count+1,
                    next_check_at=IF(check_count>=60,NULL,UTC_TIMESTAMP(6)+INTERVAL IF(check_count<15,1,30) MINUTE)
                WHERE booking_id=? AND next_check_at<=UTC_TIMESTAMP(6)
                """,booking)==0) return;
        try {
            poll(booking);
        } catch (RuntimeException ex) {
            orders.recordExhaustedLookup(booking);
            throw ex;
        }
    }

    private void poll(long booking) {
        var local=orders.get(booking);
        if(local.provider()==null) {
            orders.uncertain(booking,"ORDER_MAPPING_UNCERTAIN");
            var matches=gateway.byReceipt(local.receipt());
            if(matches.size()!=1) return;
            orders.attach(booking,matches.getFirst());
            local=orders.get(booking);
        }
        if(!local.state().equals("READY")) return;
        for(var e:gateway.payments(local.provider())) {
            if(local.provider().equals(e.order())) ledger.observe(e,null,"lookup");
            else orders.mismatch(booking,e.id());
        }
    }
}
