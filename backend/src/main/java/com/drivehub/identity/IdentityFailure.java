package com.drivehub.identity;

import org.springframework.http.HttpStatus;

public class IdentityFailure extends RuntimeException {
    public final HttpStatus status;
    public final String code;
    public IdentityFailure(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}
