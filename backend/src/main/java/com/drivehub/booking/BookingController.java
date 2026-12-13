package com.drivehub.booking;

import static com.drivehub.booking.Bookings.*;
import static com.drivehub.booking.BookingQueries.Scope.*;
import com.drivehub.identity.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name="bearerJwt")
class BookingController {
    private final RentalReservations reservations;
    private final BookingQueries queries;
    private final RentalLifecycle lifecycle;
    BookingController(RentalReservations reservations, BookingQueries queries, RentalLifecycle lifecycle) {
        this.reservations=reservations; this.queries=queries; this.lifecycle=lifecycle;
    }

    @PostMapping("/me/bookings/rentals")
    ResponseEntity<View> create(@AuthenticationPrincipal CurrentUser user, @RequestHeader("Idempotency-Key") String key,
                                @Valid @RequestBody Rental rental) {
        var result = reservations.create(user.id(),key,rental);
        return ResponseEntity.status(result.created() ? 201 : 200).body(result.booking());
    }

    @PostMapping("/me/bookings/services")
    ResponseEntity<View> appointment(@AuthenticationPrincipal CurrentUser user, @RequestHeader("Idempotency-Key") String key,
                                     @Valid @RequestBody Appointment input) {
        var result=reservations.appointment(user.id(),key,input.slotId());
        return ResponseEntity.status(result.created()?201:200).body(result.booking());
    }

    @PutMapping("/vendor/bookings/{id}/completion")
    View complete(@AuthenticationPrincipal CurrentUser user,@PathVariable long id) {
        if(!user.approvedVendor()) throw missing();
        return lifecycle.complete(user.vendorId(),id);
    }

    @PutMapping("/me/bookings/{id}/cancellation")
    View cancel(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        View result = lifecycle.cancel(user.id(),id);
        if (result.status() == Status.EXPIRED) throw new IdentityFailure(HttpStatus.CONFLICT,"HOLD_EXPIRED","The reservation has expired.");
        if (result.status() != Status.CANCELLED) throw new IdentityFailure(HttpStatus.CONFLICT,"INVALID_STATE","This reservation is past its cancellation cutoff.");
        return result;
    }

    // Spring Security separately authorizes each of these literal scopes before MVC dispatch.
    @GetMapping("/{area:me|vendor|admin}/bookings/{id}")
    View detail(@AuthenticationPrincipal CurrentUser user, @PathVariable String area, @PathVariable long id) {
        return queries.detail(access(area,user),id);
    }

    @GetMapping("/{area:me|vendor|admin}/bookings")
    Page list(@AuthenticationPrincipal CurrentUser user, @PathVariable String area, @RequestParam(required=false) Kind kind, @RequestParam(defaultValue="false") boolean upcoming, @RequestParam(required=false) Status status,
              @RequestParam(required=false) LocalDate from, @RequestParam(required=false) LocalDate to,
              @RequestParam(defaultValue="0") @Min(0) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return queries.list(access(area,user),kind,upcoming,status,from,to,page,size);
    }

    private BookingQueries.Access access(String area, CurrentUser user) {
        return switch (area) {
            case "me" -> new BookingQueries.Access(CUSTOMER,user.id());
            case "vendor" -> new BookingQueries.Access(VENDOR,user.vendorId());
            case "admin" -> new BookingQueries.Access(ADMIN,user.id());
            default -> throw missing();
        };
    }
}
