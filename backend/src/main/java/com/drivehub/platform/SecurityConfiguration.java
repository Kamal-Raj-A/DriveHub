package com.drivehub.platform;

import com.drivehub.identity.IdentityService;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.*;
import org.springframework.security.web.access.AccessDeniedHandler;

@org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
@Configuration(proxyBeanMethods=false)
class SecurityConfiguration {
    @Bean PasswordEncoder passwords() { return new BCryptPasswordEncoder(12); }

    @Bean SecurityFilterChain security(HttpSecurity http, IdentityService identity, ObjectMapper json,
            @Value("${springdoc.api-docs.enabled:false}") boolean docs) throws Exception {
        AuthenticationEntryPoint unauthorized = (request,response,error) -> {
            if (error instanceof DisabledException) {
                problem(json,response,403,"FORBIDDEN","Account disabled.");
            } else {
                response.setHeader("WWW-Authenticate","Bearer");
                problem(json,response,401,"UNAUTHENTICATED","Authentication required.");
            }
        };
        AccessDeniedHandler forbidden = (request,response,error) -> problem(json,response,403,"FORBIDDEN","Access denied.");
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(c -> c.disable())
                .oauth2ResourceServer(resource -> resource.authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden).jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
                            long id;
                            try { id = Long.parseLong(token.getSubject()); }
                            catch (NumberFormatException ex) { throw new BadCredentialsException("Invalid subject"); }
                            var current = identity.current(id,token.getClaim("sv"));
                            var authorities = current.roles().stream()
                                    .map(role -> new SimpleGrantedAuthority("ROLE_" + role.name())).toList();
                            return UsernamePasswordAuthenticationToken.authenticated(current,null,authorities);
                        })))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
                .authorizeHttpRequests(routes -> {
                    routes.requestMatchers(HttpMethod.GET,"/api/v1/workshops","/api/v1/checkout","/api/v1/health","/actuator/health").permitAll();
                    if (docs) routes.requestMatchers(HttpMethod.GET,"/v3/api-docs","/v3/api-docs/**","/swagger-ui.html","/swagger-ui/**").permitAll();
                    routes.requestMatchers(HttpMethod.POST,"/api/v1/auth/register","/api/v1/auth/register/vendor","/api/v1/auth/login","/api/v1/auth/forgot-password","/api/v1/auth/reset-password","/api/v1/auth/verify","/api/v1/auth/resend").permitAll();
                    routes.requestMatchers(HttpMethod.POST,"/api/v1/me/password").authenticated();
                    routes.requestMatchers(HttpMethod.GET,"/api/v1/me").authenticated();
                    routes.requestMatchers(HttpMethod.GET,"/api/v1/cars/*/reviews","/api/v1/services/*/reviews","/api/v1/vendors/*/reviews").permitAll();
                    routes.requestMatchers("/api/v1/me/notifications/**").authenticated();
                    routes.requestMatchers("/api/v1/me/reviews/**").hasRole("CUSTOMER");
                    routes.requestMatchers("/api/v1/admin/reviews/**","/api/v1/admin/dashboard").hasRole("ADMIN");
                    routes.requestMatchers("/api/v1/vendor/dashboard").hasRole("VENDOR");
                    routes.requestMatchers("/api/v1/me/vendor-application").hasRole("CUSTOMER");
                    routes.requestMatchers(HttpMethod.GET,"/api/v1/vendor/profile").hasRole("VENDOR");
                    routes.requestMatchers(HttpMethod.GET,"/api/v1/admin/vendor-applications").hasRole("ADMIN");
                    routes.requestMatchers(HttpMethod.PUT,"/api/v1/admin/vendors/*/decision").hasRole("ADMIN");
                    routes.requestMatchers(HttpMethod.GET,"/api/v1/cars","/api/v1/cars/filters","/api/v1/cars/*","/api/v1/cars/*/availability").permitAll();
                    routes.requestMatchers("/api/v1/vendor/cars","/api/v1/vendor/cars/**").hasRole("VENDOR");
                    routes.requestMatchers("/api/v1/admin/cars","/api/v1/admin/cars/**").hasRole("ADMIN");
                    routes.requestMatchers(HttpMethod.GET,"/api/v1/services","/api/v1/services/*","/api/v1/service-slots").permitAll();
                    routes.requestMatchers("/api/v1/vendor/services/**","/api/v1/vendor/service-slots/**","/api/v1/vendor/bookings/*/completion").hasRole("VENDOR");
                    routes.requestMatchers(HttpMethod.GET,"/api/v1/admin/services").hasRole("ADMIN");
                    routes.requestMatchers("/api/v1/me/bookings","/api/v1/me/bookings/**").hasRole("CUSTOMER");
                    routes.requestMatchers(HttpMethod.GET,"/api/v1/vendor/bookings","/api/v1/vendor/bookings/*").hasRole("VENDOR");
                    routes.requestMatchers(HttpMethod.GET,"/api/v1/admin/bookings","/api/v1/admin/bookings/*").hasRole("ADMIN");
                    routes.requestMatchers(HttpMethod.POST,"/api/v1/webhooks/razorpay").permitAll();
                    routes.requestMatchers(HttpMethod.GET,"/api/v1/me/payments").hasRole("CUSTOMER");
                    routes.requestMatchers("/api/v1/admin/payments","/api/v1/admin/payment-cases","/api/v1/admin/payment-cases/**").hasRole("ADMIN");
                    routes.requestMatchers("/api/v1/me/refunds","/api/v1/me/requests/**").hasRole("CUSTOMER");
                    routes.requestMatchers("/api/v1/vendor/requests/**","/api/v1/vendor/request-options").hasRole("VENDOR");
                    routes.requestMatchers("/api/v1/admin/refunds/**","/api/v1/admin/requests/**").hasRole("ADMIN");
                    routes.anyRequest().denyAll();
                }).build();
    }

    private static void problem(ObjectMapper json, HttpServletResponse response, int status, String code, String title) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        json.writeValue(response.getOutputStream(), Map.of("status",status,"code",code,"title",title,"detail",title,
                "requestId",UUID.randomUUID().toString()));
    }
}
