package com.drivehub.identity;

import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokensTest {
    @Test
    void requiresStrongBase64SigningMaterial() {
        assertThatThrownBy(() -> new Tokens("", 900)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new Tokens(randomKey(31), 900)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new Tokens("invalid base64", 900)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void boundsTheAccessTokenLifetime() {
        String key = randomKey(48);
        assertThatThrownBy(() -> new Tokens(key, 0)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new Tokens(key, 3601)).isInstanceOf(IllegalStateException.class);
    }

    private static String randomKey(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
