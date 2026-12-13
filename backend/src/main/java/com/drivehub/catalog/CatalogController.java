package com.drivehub.catalog;

import static com.drivehub.catalog.CatalogModels.*;
import com.drivehub.identity.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class CatalogController {
    private final CatalogService service;
    private final CatalogRepository cars;
    private final FilterCache cache;
    CatalogController(CatalogService service,CatalogRepository cars,FilterCache cache) {
        this.service=service; this.cars=cars; this.cache=cache;
    }
    @GetMapping("/cars") Page<CarView> search(@Valid @ModelAttribute Search search) { return service.search(search); }
    @GetMapping("/cars/filters") Filters filters() { return cache.get(); }
    @GetMapping("/cars/{id}") CarView car(@PathVariable long id) { return cars.publicCar(id); }
    @GetMapping("/cars/{id}/availability")
    Preview preview(@PathVariable long id,@RequestParam LocalDate startDate,@RequestParam LocalDate endDate) {
        return service.preview(id,startDate,endDate);
    }
    @GetMapping("/vendor/cars") @SecurityRequirement(name="bearerJwt")
    Page<Listing> fleet(@AuthenticationPrincipal CurrentUser user,@RequestParam(defaultValue="0") @Min(0) int page,
                       @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return cars.listings(user.vendorId(),null,null,page,size);
    }
    @PostMapping("/vendor/cars") @ResponseStatus(HttpStatus.CREATED) @SecurityRequirement(name="bearerJwt")
    Listing create(@AuthenticationPrincipal CurrentUser user,@Valid @RequestBody Input input) {
        return service.create(user.vendorId(),input);
    }
    @GetMapping("/vendor/cars/{id}") @SecurityRequirement(name="bearerJwt")
    Listing owned(@AuthenticationPrincipal CurrentUser user,@PathVariable long id) { return cars.owned(id,user.vendorId()); }

    @PutMapping("/vendor/cars/{id}") @SecurityRequirement(name="bearerJwt")
    Listing update(@AuthenticationPrincipal CurrentUser user,@PathVariable long id,@Valid @RequestBody Input input) {
        return service.edit(id,user.vendorId(),input);
    }

    @PutMapping("/vendor/cars/{id}/reactivation")
    Listing reactivate(@AuthenticationPrincipal CurrentUser user,@PathVariable long id) {
        return service.reactivate(id,user.vendorId());
    }

    @DeleteMapping("/vendor/cars/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @SecurityRequirement(name="bearerJwt")
    void remove(@AuthenticationPrincipal CurrentUser user,@PathVariable long id) { service.deactivate(id,user.vendorId()); }

    @GetMapping("/vendor/cars/{id}/calendar") @SecurityRequirement(name="bearerJwt")
    List<Day> calendar(@AuthenticationPrincipal CurrentUser user,@PathVariable long id,
                       @RequestParam LocalDate startDate,@RequestParam LocalDate endDate) {
        return service.calendar(id,user.vendorId(),startDate,endDate);
    }
    @PostMapping("/vendor/cars/{id}/blocks") @ResponseStatus(HttpStatus.CREATED) @SecurityRequirement(name="bearerJwt")
    void block(@AuthenticationPrincipal CurrentUser user,@PathVariable long id,@Valid @RequestBody Block block) {
        service.block(id,user.vendorId(),block);
    }

    @DeleteMapping("/vendor/cars/{id}/blocks") @ResponseStatus(HttpStatus.NO_CONTENT) @SecurityRequirement(name="bearerJwt")
    void unblock(@AuthenticationPrincipal CurrentUser user,@PathVariable long id,
                 @RequestParam LocalDate startDate,@RequestParam LocalDate endDate) {
        service.unblock(id,user.vendorId(),startDate,endDate);
    }
    @GetMapping("/admin/cars") @SecurityRequirement(name="bearerJwt")
    Page<Listing> admin(@RequestParam(required=false) @Pattern(regexp="PENDING|APPROVED|REJECTED") String status,
                        @RequestParam(required=false) Boolean active,@RequestParam(defaultValue="0") @Min(0) int page,
                        @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return cars.listings(null,status,active,page,size);
    }
    @PutMapping("/admin/cars/{id}/decision") @SecurityRequirement(name="bearerJwt")
    Listing decision(@AuthenticationPrincipal CurrentUser user,@PathVariable long id,@Valid @RequestBody Review review) {
        return service.decide(id,user.id(),review);
    }
    @DeleteMapping("/admin/cars/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @SecurityRequirement(name="bearerJwt")
    void deactivate(@PathVariable long id) { service.deactivate(id,null); }
}
