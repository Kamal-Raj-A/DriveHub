package com.drivehub.booking;

import com.drivehub.identity.IdentityFailure;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.List;
import org.springframework.http.HttpStatus;

final class Bookings {
    enum Kind { RENTAL, SERVICE }
    record Appointment(@Positive long slotId) {}
    enum Status { PENDING, CONFIRMED, CANCELLED, EXPIRED, COMPLETED }
    record Rental(@Positive long carId, @NotNull LocalDate startDate, @NotNull LocalDate endDate) {}
    record View(String id, String kind, String carId, String vehicle, String pickup,
                LocalDate startDate, LocalDate endDate, long unitPriceMinor, int quantity, long totalMinor,
                String currency, Status status, Instant createdAt, Instant expiresAt, boolean canCancel,String paymentStatus,
                String slotId,String service,Instant startsAt,Instant endsAt,boolean canComplete) {}
    record Result(View booking, boolean created) {}
    record Page(List<View> items, int page, int size, long totalElements) {}
    static IdentityFailure missing() {
        return new IdentityFailure(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Booking or car unavailable.");
    }
    static IdentityFailure unavailable() {
        return new IdentityFailure(HttpStatus.CONFLICT, "RESOURCE_UNAVAILABLE", "These dates are no longer available.");
    }
    static IdentityFailure invalid(String message) {
        return new IdentityFailure(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
