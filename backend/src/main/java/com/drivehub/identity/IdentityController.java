package com.drivehub.identity;

import static com.drivehub.identity.IdentityDtos.*;
import io.swagger.v3.oas.annotations.security.*;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import jakarta.validation.Valid;
import java.util.List;
import com.drivehub.platform.RequestLimits;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@SecurityScheme(name="bearerJwt", type=SecuritySchemeType.HTTP, scheme="bearer", bearerFormat="JWT")
class IdentityController {
    private final IdentityService service;
    private final IdentityMapper mapper;

    private final RequestLimits limits;

    IdentityController(IdentityService service, IdentityMapper mapper, RequestLimits limits) {
        this.limits = limits; this.service = service; this.mapper = mapper; }

    @PostMapping("/auth/register") @ResponseStatus(HttpStatus.CREATED)
    Profile register(@RequestBody @Valid Registration input) { return service.register(input, null); }

    @PostMapping("/auth/register/vendor") @ResponseStatus(HttpStatus.CREATED)
    Profile vendor(@RequestBody @Valid VendorRegistration input) {
        return service.register(new Registration(input.displayName(),input.email(),input.password()),
                new ApplicationInput(input.businessName(),input.city()));
    }

    @PostMapping("/auth/login")
    Session login(@RequestBody @Valid Login input, HttpServletResponse response) {
        limits.checkLogin(input.email(), response);
        return service.login(input);
    }

    @GetMapping("/me") @SecurityRequirement(name="bearerJwt")
    Profile me(@AuthenticationPrincipal CurrentUser current) { return mapper.profile(current); }

    @PostMapping("/me/vendor-application") @ResponseStatus(HttpStatus.CREATED) @SecurityRequirement(name="bearerJwt")
    VendorView apply(@AuthenticationPrincipal CurrentUser current, @Valid @RequestBody ApplicationInput input) {
        return service.apply(current.id(),input);
    }

    @GetMapping({"/me/vendor-application","/vendor/profile"}) @SecurityRequirement(name="bearerJwt")
    VendorView application(@AuthenticationPrincipal CurrentUser current) { return service.application(current.id()); }

    @GetMapping("/admin/vendor-applications") @SecurityRequirement(name="bearerJwt")
    List<VendorView> pending() { return service.pending(); }

    @PutMapping("/admin/vendors/{id}/decision") @SecurityRequirement(name="bearerJwt")
    VendorView decide(@PathVariable long id, @AuthenticationPrincipal CurrentUser current, @Valid @RequestBody Decision input) {
        return service.decide(id,current.id(),input);
    }
}
