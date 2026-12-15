package com.drivehub.payment;

import tools.jackson.databind.JsonNode;
import com.drivehub.identity.IdentityFailure;
import java.util.List;
import org.springframework.http.HttpStatus;

interface PaymentGateway {
    record Order(String id,String receipt,long amount,String currency) {}
    record Evidence(String id,String order,long amount,String currency,String status,boolean captured) {
        static Evidence parse(JsonNode n) {
            var amount=n.path("amount");
            if (!n.path("id").asText("").matches("pay_[A-Za-z0-9]{1,76}") ||
                    !n.path("order_id").asText("").matches("order_[A-Za-z0-9]{1,74}") ||
                    !amount.isIntegralNumber() || !amount.canConvertToLong() || amount.longValue()<0 ||
                    !n.path("currency").asText("").matches("[A-Z]{3}") ||
                    !n.path("status").isString() || !n.path("status").asText("").matches("[a-z_]{1,32}") ||
                    !n.path("captured").isBoolean()) throw invalid();
            return new Evidence(n.get("id").asText(),n.get("order_id").asText(),amount.longValue(),
                    n.get("currency").asText(),n.get("status").asText(),n.get("captured").booleanValue());
        }
    }
    static IdentityFailure invalid() {return new IdentityFailure(HttpStatus.BAD_REQUEST,"INVALID_EVIDENCE","Invalid payment evidence.");}
    class Unavailable extends RuntimeException {
        final String reason;
        Unavailable() {this("PROVIDER_UNAVAILABLE");}
        Unavailable(String reason) {super("The payment provider could not verify the request.");this.reason=reason;}
    }
    Order create(String receipt,long amount);
    List<Order> byReceipt(String receipt);
    Evidence payment(String paymentId);
    List<Evidence> payments(String orderId);
}
