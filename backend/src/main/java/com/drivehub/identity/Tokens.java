package com.drivehub.identity;

import java.time.Instant;
import java.util.Base64;
import javax.crypto.spec.SecretKeySpec;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

@Configuration(proxyBeanMethods=false)
class Tokens {
    static final String ISSUER = "https://drivehub.local";
    static final String AUDIENCE = "drivehub-api";
    private final SecretKeySpec key;
    final int lifetime;
    Tokens(@Value("${JWT_SIGNING_SECRET:}") String secret, @Value("${JWT_TTL_SECONDS:900}") int lifetime) {
        byte[] bytes = Base64.getDecoder().decode(secret);
        if (bytes.length < 32 || lifetime < 1 || lifetime > 3600) {
            throw new IllegalStateException("Configure a random 32-byte or longer Base64 JWT signing key and a lifetime of 1–3600 seconds.");
        }
        key = new SecretKeySpec(bytes, "HmacSHA256");
        this.lifetime = lifetime;
    }
    @Bean JwtEncoder encoder() { return new NimbusJwtEncoder(new ImmutableSecret<>(key)); }

    @Bean JwtDecoder decoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(jwt -> {
            Instant now = Instant.now();
            if (!ISSUER.equals(jwt.getClaimAsString("iss")) || jwt.getAudience() == null || !jwt.getAudience().contains(AUDIENCE)
                    || jwt.getSubject() == null || !jwt.getSubject().matches("[1-9][0-9]{0,18}")
                    || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(now)
                    || jwt.getIssuedAt() == null || jwt.getIssuedAt().isAfter(now)
                    || jwt.getExpiresAt().isAfter(jwt.getIssuedAt().plusSeconds(3600))
                    || (jwt.getNotBefore() != null && jwt.getNotBefore().isAfter(now))) {
                return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
            }
            return OAuth2TokenValidatorResult.success();
        });
        return decoder;
    }
}
