package com.drivehub.platform;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(com.drivehub.identity.IdentityFailure.class)
    ProblemDetail identityFailure(com.drivehub.identity.IdentityFailure failure) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(failure.status, failure.getMessage());
        problem.setProperty("code", failure.code);
        problem.setProperty("requestId", UUID.randomUUID().toString());
        return problem;
    }

    @Override
    protected org.springframework.http.ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, org.springframework.http.HttpHeaders headers,
            org.springframework.http.HttpStatusCode status, org.springframework.web.context.request.WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "The request could not be processed.");
        problem.setProperty("code", status.value() == 400 ? "VALIDATION_ERROR" : "REQUEST_ERROR");
        problem.setProperty("requestId", UUID.randomUUID().toString());
        return super.handleExceptionInternal(ex, problem, headers, status, request);
    }

    @ExceptionHandler(org.springframework.dao.PessimisticLockingFailureException.class)
    org.springframework.http.ResponseEntity<ProblemDetail> busy() {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Inventory is busy. Retry shortly.");
        problem.setProperty("code", "INVENTORY_BUSY");
        problem.setProperty("requestId", UUID.randomUUID().toString());
        return org.springframework.http.ResponseEntity.status(503).header("Retry-After","1").body(problem);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpectedFailure(Exception error) {
        String requestId = UUID.randomUUID().toString();
        LOG.error("Unexpected request failure. requestId={} type={}", requestId, error.getClass().getSimpleName());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected server error occurred.");
        problem.setProperty("code", "INTERNAL_ERROR");
        problem.setProperty("requestId", requestId);
        return problem;
    }
}
