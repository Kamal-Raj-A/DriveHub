package com.drivehub.servicing;

import static com.drivehub.servicing.Maintenance.*;
import com.drivehub.identity.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class ServiceController {
    private final Maintenance services;
    ServiceController(Maintenance services) {this.services=services;}

    private long vendor(CurrentUser user) {
        if(!user.approvedVendor()) throw new IdentityFailure(HttpStatus.FORBIDDEN,"VENDOR_REQUIRED","Vendor approval required.");
        return user.vendorId();
    }

    @GetMapping({"/services","/{area:vendor|admin}/services"})
    Page<Item> list(@AuthenticationPrincipal CurrentUser user,@PathVariable(required=false) String area,
                    @RequestParam(required=false) @Size(max=100) String city,@RequestParam(required=false) Category category,
                    @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return services.list("vendor".equals(area)?vendor(user):null,area==null,city,category,page,size);
    }

    @GetMapping({"/services/{id}","/{area:vendor}/services/{id}"})
    Item get(@AuthenticationPrincipal CurrentUser user,@PathVariable(required=false) String area,@PathVariable long id) {
        return services.get(id,area==null?null:vendor(user));
    }

    @PostMapping("/vendor/services")
    @ResponseStatus(HttpStatus.CREATED)
    Item create(@AuthenticationPrincipal CurrentUser user,@Valid @RequestBody Input input) {
        return services.save(vendor(user),null,input);
    }

    @PutMapping("/vendor/services/{id}")
    Item edit(@AuthenticationPrincipal CurrentUser user,@PathVariable long id,@Valid @RequestBody Input input) {
        return services.save(vendor(user),id,input);
    }

    @GetMapping({"/service-slots","/{area:vendor}/service-slots"})
    Page<Appointment> slots(@AuthenticationPrincipal CurrentUser user,@PathVariable(required=false) String area,
                            @RequestParam @Positive long serviceId,@RequestParam(required=false) LocalDate date,
                            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return services.slots(area==null?null:vendor(user),serviceId,date,page,size);
    }

    @PostMapping("/vendor/service-slots")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,String> publish(@AuthenticationPrincipal CurrentUser user,@Valid @RequestBody Publish input) {
        return Map.of("id",services.publish(vendor(user),input));
    }

    @PutMapping("/vendor/service-slots/{id}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void block(@AuthenticationPrincipal CurrentUser user,@PathVariable long id) {
        services.block(vendor(user),id);
    }
}
