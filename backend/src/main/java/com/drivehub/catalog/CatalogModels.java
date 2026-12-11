package com.drivehub.catalog;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;

final class CatalogModels {
    enum VehicleType { HATCHBACK, SEDAN, SUV, MUV, COUPE, CONVERTIBLE, VAN, PICKUP }
    enum Fuel { PETROL, DIESEL, ELECTRIC, HYBRID, CNG }
    enum Transmission { MANUAL, AUTOMATIC }
    enum Decision { APPROVED, REJECTED }
    enum Sort { RECENT, PRICE_ASC, PRICE_DESC }

    record Input(@NotBlank @Size(max=80) String make, @NotBlank @Size(max=80) String model,
                 @NotNull @Min(1886) Integer year,
                 @NotBlank @Size(max=32) @Pattern(regexp="[A-Za-z0-9 -]+") String registration,
                 @NotNull VehicleType vehicleType, @NotNull Fuel fuel, @NotNull Transmission transmission,
                 @Min(1) @Max(20) int seats, @NotBlank @Size(max=100) String city,
                 @NotBlank @Size(max=220) String pickupLocation,
                 @NotNull @DecimalMin("1.00") @Digits(integer=9,fraction=2) BigDecimal dailyPrice,
                 @NotBlank @Size(max=2000) String description,
                 @NotNull @Size(max=8) List<@NotBlank @Size(max=2048) String> imageUrls) {
        @AssertTrue public boolean isYearValid() { return year == null || year <= Year.now().getValue()+1; }
        @AssertTrue public boolean isRegistrationValid() {
            return registration == null || registration.chars().anyMatch(Character::isLetterOrDigit);
        }
        @AssertTrue public boolean isImagesValid() {
            return imageUrls == null || imageUrls.stream().allMatch(Input::httpsImage);
        }
        private static boolean httpsImage(String image) {
            if (image == null) return false;
            try {
                URI uri = URI.create(image);
                return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                        && uri.getUserInfo() == null && uri.getFragment() == null;
            } catch (IllegalArgumentException ex) { return false; }
        }
    }
    record Review(@NotNull Decision decision, @Size(max=500) String reason) {
        @AssertTrue public boolean isReasonValid() { return decision != Decision.REJECTED || reason != null && !reason.isBlank(); }
    }
    record Block(@NotNull LocalDate startDate, @NotNull LocalDate endDate, @NotBlank @Size(max=500) String reason) {}
    record Search(@Size(max=100) String city, @Size(max=80) String make, VehicleType vehicleType, Fuel fuel,
                  Transmission transmission, @Min(1) @Max(20) Integer seats,
                  @PositiveOrZero Long minDailyRateMinor, @PositiveOrZero Long maxDailyRateMinor,
                  LocalDate startDate, LocalDate endDate, Sort sort,
                  @PositiveOrZero Integer page, @Min(1) @Max(100) Integer size) {}
    record CarView(String id, String vendor, String make, String model, Integer year, String vehicleType, String fuel,
                   String transmission, int seats, String city, String pickupLocation,
                   long dailyRateMinor, BigDecimal dailyPrice, String description, List<String> imageUrls) {}
    record Listing(CarView car, String registration, String approvalStatus, boolean active, String decisionReason) {}
    record Page<T>(List<T> items, int page, int size, long totalElements) {}
    record Preview(String carId, LocalDate startDate, LocalDate endDate, boolean available, Long quoteMinor, String currency, long unitPriceMinor, long quantity) {}
    record Day(LocalDate date, String status) {}
    record Filters(List<String> cities, List<String> makes, List<String> transmissions) {}
}
