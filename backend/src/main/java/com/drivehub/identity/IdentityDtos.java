package com.drivehub.identity;

import java.time.Instant;
import java.util.Set;
import jakarta.validation.constraints.*;

public final class IdentityDtos {
    private IdentityDtos() {}
    public record Registration(@NotBlank @Size(max=120) String displayName,
            @NotBlank @Email @Size(max=254) String email, @NotBlank @Size(min=12,max=72) String password) {}
    public record VendorRegistration(@NotBlank @Size(max=120) String displayName,
            @NotBlank @Email @Size(max=254) String email, @NotBlank @Size(min=12,max=72) String password,
            @NotBlank @Size(max=160) String businessName, @NotBlank @Size(max=100) String city) {}
    public record Login(@NotBlank @Email @Size(max=254) String email, @NotBlank @Size(max=72) String password) {}
    public record ApplicationInput(@NotBlank @Size(max=160) String businessName, @NotBlank @Size(max=100) String city) {}
    public record Decision(@NotNull @Pattern(regexp="APPROVED|REJECTED") String decision, @NotBlank @Size(max=500) String reason) {}
    public record Profile(String id, String displayName, String email, Set<Role> roles, String vendorApplicationStatus) {}
    public record VendorView(String id, String businessName, String city, String approvalStatus) {}
    public record Session(String accessToken, Instant expiresAt, Profile user) {}
}
