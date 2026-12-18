package com.drivehub.payment;

import com.drivehub.identity.IdentityFailure;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
class PaymentSettings {
    final String keyId;
    private final String secret, webhookSecret;
    final boolean available;
    PaymentSettings(@Value("${drivehub.payments.razorpay.enabled}") boolean enabled,
                    @Value("${drivehub.payments.razorpay.key-id}") String keyId,
                    @Value("${drivehub.payments.razorpay.key-secret}") String secret,
                    @Value("${drivehub.payments.razorpay.webhook-secret}") String webhookSecret) {
        this.keyId=keyId; this.secret=secret; this.webhookSecret=webhookSecret;
        available=enabled && keyId.matches("rzp_test_[A-Za-z0-9]+") && !secret.isBlank() && !webhookSecret.isBlank();
    }
    void requireAvailable() {
        if (!available) throw new IdentityFailure(HttpStatus.SERVICE_UNAVAILABLE,"PAYMENTS_UNAVAILABLE","Test checkout is currently unavailable. Try again later.");
    }
    String authorization() {
        requireAvailable();
        return "Basic "+java.util.Base64.getEncoder().encodeToString((keyId+":"+secret).getBytes(StandardCharsets.UTF_8));
    }
    void verifyCheckout(String order,String payment,String signature) {
        verify(secret,(order+"|"+payment).getBytes(StandardCharsets.UTF_8),signature);
    }
    void verifyWebhook(byte[] body,String signature) { verify(webhookSecret,body,signature); }
    private void verify(String key,byte[] bytes,String signature) {
        requireAvailable();
        try {
            var mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            if (signature!=null && signature.matches("[0-9a-fA-F]{64}")
                    && MessageDigest.isEqual(mac.doFinal(bytes),HexFormat.of().parseHex(signature))) return;
        } catch (GeneralSecurityException e) {throw new IllegalStateException(e);}
        throw new IdentityFailure(HttpStatus.UNAUTHORIZED,"INVALID_SIGNATURE","Payment signature verification failed.");
    }
}
