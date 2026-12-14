package com.drivehub.payment;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.function.Function;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class RazorpayGateway implements PaymentGateway {
    private final HttpClient http;
    private final Duration timeout;
    private final PaymentSettings settings;
    private final ObjectMapper json;
    RazorpayGateway(PaymentSettings settings,ObjectMapper json,
                    @Value("${drivehub.payments.connect-timeout:PT3S}") Duration connect,
                    @Value("${drivehub.payments.request-timeout:PT8S}") Duration timeout) {
        this.settings=settings; this.json=json; this.timeout=timeout;
        http=HttpClient.newBuilder().connectTimeout(connect).followRedirects(HttpClient.Redirect.NEVER).build();
    }
    private JsonNode request(String path,Map<String,Object> body) {
        try {
            var req=HttpRequest.newBuilder(URI.create("https://api.razorpay.com/v1/"+path)).timeout(timeout)
                    .header("Authorization",settings.authorization()).header("Accept","application/json");
            if(body!=null) req.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body)));
            var res=http.send(req.build(),HttpResponse.BodyHandlers.ofByteArray());
            if(res.statusCode()/100!=2) throw new Unavailable("PROVIDER_HTTP_"+res.statusCode());
            return json.readTree(res.body());
        } catch(InterruptedException e) {Thread.currentThread().interrupt(); throw new Unavailable();}
        catch(IOException | JacksonException e) {throw new Unavailable();}
    }
    private Order order(JsonNode n) {
        if (!n.path("id").asText("").matches("order_[A-Za-z0-9]{1,74}") || !n.path("amount").isIntegralNumber()
                || !n.path("amount").canConvertToLong()) throw new Unavailable();
        return new Order(n.get("id").asText(),n.path("receipt").asText(""),n.get("amount").longValue(),n.path("currency").asText(""));
    }
    public Order create(String receipt,long amount) {
        return order(request("orders",Map.of("receipt",receipt,"amount",amount,"currency","INR","partial_payment",false)));
    }
    private <T> List<T> items(String path,Function<JsonNode,T> mapper) {
        var items=request(path,null).path("items");
        if(!items.isArray()) throw new Unavailable();
        var result=new ArrayList<T>();
        items.forEach(item->result.add(mapper.apply(item)));
        return result;
    }
    public List<Order> byReceipt(String receipt) {return items("orders?count=2&receipt="+receipt,this::order);}
    public Evidence payment(String id) {return Evidence.parse(request("payments/"+id,null));}
    public List<Evidence> payments(String id) {return items("orders/"+id+"/payments",Evidence::parse);}
}
