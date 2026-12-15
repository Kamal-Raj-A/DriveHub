package com.drivehub.platform;

import com.drivehub.identity.IdentityFailure;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

// Bound DTO input before deserialization, even without Content-Length.
// Razorpay reads the raw servlet stream separately with its own 64 KiB cap.
@ControllerAdvice(basePackages = "com.drivehub")
class RequestBodyLimit extends RequestBodyAdviceAdapter {
    private static final int MAX_BYTES = 256 * 1024;

    @Override
    public boolean supports(MethodParameter parameter, Type type, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage input, MethodParameter parameter, Type type,
                                            Class<? extends HttpMessageConverter<?>> converter) throws IOException {
        if (input.getHeaders().getContentLength() > MAX_BYTES) throw tooLarge();
        byte[] bytes = input.getBody().readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) throw tooLarge();
        return new HttpInputMessage() {
            private final InputStream body = new ByteArrayInputStream(bytes);
            public InputStream getBody() { return body; }
            public HttpHeaders getHeaders() { return input.getHeaders(); }
        };
    }

    private static IdentityFailure tooLarge() {
        return new IdentityFailure(HttpStatus.PAYLOAD_TOO_LARGE, "BODY_TOO_LARGE", "Request exceeds 256 KiB.");
    }
}
