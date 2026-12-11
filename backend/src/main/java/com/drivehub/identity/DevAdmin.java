package com.drivehub.identity;

import jakarta.validation.Validator;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.beans.factory.annotation.Value;

@Configuration(proxyBeanMethods=false)
@Profile("dev")
@ConditionalOnProperty(name="DEV_ADMIN_ENABLED",havingValue="true")
class DevAdmin {
    @Bean ApplicationRunner provisionAdmin(IdentityService service, Validator validator,
            @Value("${DEV_ADMIN_EMAIL:}") String email, @Value("${DEV_ADMIN_PASSWORD:}") String password) {
        return args -> {
            var input = new IdentityDtos.Registration("Development administrator",email,password);
            if (!validator.validate(input).isEmpty()) throw new IllegalStateException("Invalid development admin configuration.");
            service.bootstrap(input);
        };
    }
}
