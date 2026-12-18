package com.drivehub.payment;

import com.drivehub.identity.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class PaymentController {
    record Availability(boolean available){}
    @GetMapping("/checkout")
    Availability availability(){return new Availability(settings.available);}
    private final PaymentSettings settings;
    private final CheckoutService checkout;
    private final WebhookInbox inbox;
    private final PaymentReports reports;
    PaymentController(PaymentSettings settings,CheckoutService checkout,WebhookInbox inbox,PaymentReports reports) {
        this.settings=settings;this.checkout=checkout;this.inbox=inbox;this.reports=reports;
    }
    @PostMapping("/me/bookings/{id}/payment-order")
    ResponseEntity<CheckoutService.Checkout> create(@PathVariable long id,@AuthenticationPrincipal CurrentUser user) {
        var r=checkout.order(user.id(),id);
        var response=ResponseEntity.status(r.status()).cacheControl(CacheControl.noStore());
        if(r.status()==202) response.header("Retry-After","5");
        return response.body(r.body());
    }
    record Callback(@NotNull @Pattern(regexp="order_[A-Za-z0-9]{1,74}") String razorpay_order_id,
                    @NotNull @Pattern(regexp="pay_[A-Za-z0-9]{1,76}") String razorpay_payment_id,
                    @NotNull @Size(max=128) String razorpay_signature) {}
    record Verification(String disposition) {}
    @PostMapping("/me/bookings/{id}/payment-verification")
    Verification verify(@PathVariable long id,@AuthenticationPrincipal CurrentUser user,@Valid @RequestBody Callback c) {
        return new Verification(checkout.verify(user.id(),id,c.razorpay_order_id(),c.razorpay_payment_id(),c.razorpay_signature()));
    }
    @PostMapping(value="/webhooks/razorpay",consumes=MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void webhook(HttpServletRequest req) throws IOException {
        int limit=64*1024;
        if(req.getContentLengthLong()>limit) throw tooLarge();
        var bytes=req.getInputStream().readNBytes(limit+1);
        if(bytes.length>limit) throw tooLarge();
        inbox.receive(req.getHeader("x-razorpay-event-id"),bytes,req.getHeader("X-Razorpay-Signature"));
    }
    private IdentityFailure tooLarge() {return new IdentityFailure(HttpStatus.PAYLOAD_TOO_LARGE,"BODY_TOO_LARGE","Webhook exceeds 64 KiB.");}

    @GetMapping("/me/payments")
    List<PaymentReports.Payment> history(@AuthenticationPrincipal CurrentUser user,@RequestParam(required=false) Long bookingId,
                                         @RequestParam(defaultValue="0") @Min(0) int page) {
        return reports.payments(user.id(),bookingId,page);
    }
    @GetMapping("/admin/payments")
    List<PaymentReports.Payment> payments(@RequestParam(required=false) Long bookingId,@RequestParam(defaultValue="0") @Min(0) int page) {
        return reports.payments(null,bookingId,page);
    }
    @GetMapping("/admin/payment-cases")
    List<PaymentReports.Review> reviews(@RequestParam(defaultValue="OPEN") @Pattern(regexp="OPEN|RESOLVED") String state,
                                       @RequestParam(defaultValue="0") @Min(0) int page) {return reports.reviews(state,page);}
    @PostMapping("/admin/payment-cases/{id}/reconcile") @ResponseStatus(HttpStatus.ACCEPTED)
    void retry(@PathVariable long id) {reports.retry(id);}
    record Resolution(@NotBlank @Size(max=500) String note,@NotBlank @Size(max=120) String reference,boolean refundConfirmed) {}
    @PutMapping("/admin/payment-cases/{id}/resolution") @ResponseStatus(HttpStatus.NO_CONTENT)
    void resolve(@AuthenticationPrincipal CurrentUser user,@PathVariable long id,@Valid @RequestBody Resolution body) {
        reports.resolve(id,user.id(),body.note().strip(),body.reference().strip(),body.refundConfirmed());
    }
    @ExceptionHandler({PaymentGateway.Unavailable.class,org.springframework.dao.TransientDataAccessException.class,
            org.springframework.dao.DataAccessResourceFailureException.class,org.springframework.transaction.CannotCreateTransactionException.class})
    ResponseEntity<ProblemDetail> unavailable() {
        var problem=ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,"Payment processing is temporarily unavailable. Retry shortly.");
        problem.setProperty("code","PAYMENT_RETRY");
        return ResponseEntity.status(503).header("Retry-After","3").body(problem);
    }
}
