package com.drivehub.identity;

import com.drivehub.platform.RequestLimits;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class RecoveryController {
    private final Recovery service;
    private final RequestLimits limits;
    RecoveryController(Recovery service,RequestLimits limits){this.service=service;this.limits=limits;}
    record Address(@Email @NotBlank @Size(max=254) String email){}
    record Verify(@Email @NotBlank @Size(max=254) String email,@NotNull @Pattern(regexp="[0-9]{6}") String code){}
    record Reset(@NotNull @Pattern(regexp="[A-Za-z0-9_-]{43}") String token,@NotBlank String password,@NotBlank String confirm){}
    record Change(@NotBlank String current,@NotBlank String password,@NotBlank String confirm){}
    private void match(String a,String b){
        if(!a.equals(b))throw new IdentityFailure(HttpStatus.BAD_REQUEST,"MISMATCH","Passwords do not match.");
    }
    @PostMapping("/auth/forgot-password")
    java.util.Map<String,String> forgot(@RequestBody @Valid Address body,HttpServletResponse res){
        limits.checkAccount("forgot",body.email(),res,4);
        service.issue(body.email(),false);
        return java.util.Map.of("message","If an eligible account exists with this email, password reset instructions will be sent.");
    }
    @PostMapping("/auth/resend") @ResponseStatus(HttpStatus.NO_CONTENT)
    void resend(@RequestBody @Valid Address body,HttpServletResponse res){
        limits.checkAccount("resend",body.email(),res,4);
        service.issue(body.email(),true);
    }
    @PostMapping("/auth/verify") @ResponseStatus(HttpStatus.NO_CONTENT)
    void verify(@RequestBody @Valid Verify body,HttpServletResponse res){
        limits.checkAccount("verify",body.email(),res,10);
        if(!service.verify(body.email(),body.code()))throw new IdentityFailure(HttpStatus.BAD_REQUEST,"INVALID_CODE","Incorrect, expired or exhausted code. Request a new one.");
    }
    @PostMapping("/auth/reset-password") @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@RequestBody @Valid Reset body){
        match(body.password(),body.confirm());service.reset(body.token(),body.password());
    }
    @PostMapping("/me/password") @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@AuthenticationPrincipal CurrentUser user,@RequestBody @Valid Change body,HttpServletResponse res){
        limits.checkAccount("password",user.email(),res,6);
        match(body.password(),body.confirm());service.change(user,body.current(),body.password());
    }
}
