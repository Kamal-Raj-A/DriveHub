package com.drivehub.payment;

import com.drivehub.identity.IdentityFailure;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
class CheckoutService {
    record Checkout(String state,String providerOrderId,String keyId,long amountMinor,String currency,Instant expiresAt) {}
    record Result(int status,Checkout body) {}
    private final PaymentSettings config;
    private final OrderTransactions orders;
    private final PaymentGateway gateway;
    private final CaptureLedger ledger;
    CheckoutService(PaymentSettings config,OrderTransactions orders,PaymentGateway gateway,CaptureLedger ledger) {
        this.config=config;this.orders=orders;this.gateway=gateway;this.ledger=ledger;
    }
    private OrderTransactions.Intent eligible(long user,long booking) {
        var intent=orders.prepare(user,booking);
        if(intent==null) throw new IdentityFailure(HttpStatus.CONFLICT,"HOLD_INELIGIBLE","This booking is no longer payable.");
        return intent;
    }
    Result order(long user,long booking) {
        config.requireAvailable();
        var intent=eligible(user,booking);
        boolean creator=intent.creator();
        if(creator) {
            var local=intent.order();
            try {orders.attach(booking,gateway.create(local.receipt(),local.amount()));}
            catch(PaymentGateway.Unavailable e) {orders.uncertain(booking,e.reason);}
            intent=eligible(user,booking);
        }
        var local=intent.order();
        boolean ready=local.state().equals("READY");
        return new Result(ready?(creator?201:200):202,new Checkout(local.state(),ready?local.provider():null,
                ready?config.keyId:null,local.amount(),local.currency(),intent.expires()));
    }
    String verify(long user,long booking,String orderId,String paymentId,String signature) {
        config.requireAvailable();
        var local=orders.ownedOrder(user,booking);
        if(!local.provider().equals(orderId)) throw PaymentGateway.invalid();
        config.verifyCheckout(local.provider(),paymentId,signature);
        var evidence=gateway.payment(paymentId);
        if(!paymentId.equals(evidence.id()) || !orderId.equals(evidence.order())) {
            orders.mismatch(booking,paymentId);
            throw PaymentGateway.invalid();
        }
        return ledger.observe(evidence,null,"lookup");
    }
}
