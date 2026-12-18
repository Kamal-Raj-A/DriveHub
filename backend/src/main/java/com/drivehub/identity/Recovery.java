package com.drivehub.identity;

import com.drivehub.notification.Delivery;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional
class Recovery {
    private final JdbcTemplate db;
    private final Delivery delivery;
    private final PasswordEncoder encoder;
    private final SecureRandom random=new SecureRandom();
    private final SecretKeySpec key;
    private final String origin;
    private final int otpMinutes,resetMinutes;
    Recovery(JdbcTemplate db,Delivery delivery,PasswordEncoder encoder,
            @Value("${JWT_SIGNING_SECRET}") String secret,@Value("${FRONTEND_URL:http://127.0.0.1:5173}") String origin,
            @Value("${OTP_MINUTES:10}") int otpMinutes,@Value("${RESET_MINUTES:15}") int resetMinutes) {
        this.db=db; this.delivery=delivery; this.encoder=encoder; this.origin=origin;
        this.otpMinutes=otpMinutes;this.resetMinutes=resetMinutes;
        this.key=new SecretKeySpec(Base64.getDecoder().decode(secret),"HmacSHA256");
    }
    private byte[] digest(String value) {
        try {
            Mac mac=Mac.getInstance("HmacSHA256");mac.init(key);
            return mac.doFinal(("drivehub:challenge:"+value).getBytes(UTF_8));
        } catch(GeneralSecurityException e){throw new IllegalStateException(e);}
    }
    private record Owner(long id,String email,String password,boolean pending){}
    private Owner lock(String email) {
        return db.query("SELECT * FROM users WHERE email_normalized=? AND status='ACTIVE' FOR UPDATE",
            (r,n)->new Owner(r.getLong("id"),r.getString("email_normalized"),r.getString("password_hash"),
                "PENDING".equals(r.getString("verification"))),email.strip().toLowerCase(Locale.ROOT))
            .stream().findFirst().orElse(null);
    }
    void issue(String email, boolean otp) {
        var u=lock(email);
        if(u==null || otp&&!u.pending) return;
        String purpose=otp?"VERIFY":"RESET";
        if(otp && Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM account_challenges WHERE user_id=? AND purpose=? AND issued_at>UTC_TIMESTAMP(6)-INTERVAL 60 SECOND)",Boolean.class,u.id,purpose))) return;
        byte[] bytes=new byte[32]; random.nextBytes(bytes);
        String value=otp?String.format(Locale.ROOT,"%06d",random.nextInt(1000000)):Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        byte[] hash=digest(otp?"verify:"+u.id+":"+u.email+":"+value:"reset:"+value);
        db.update("DELETE FROM account_challenges WHERE user_id=? AND purpose=?",u.id,purpose);
        db.update("INSERT INTO account_challenges(user_id,purpose,email,digest,issued_at,expires_at) VALUES(?,?,?,?,UTC_TIMESTAMP(6),TIMESTAMPADD(MINUTE,?,UTC_TIMESTAMP(6)))",
            u.id,purpose,u.email,hash,otp?otpMinutes:resetMinutes);
        delivery.mail(u.email,otp?"Verify your DriveHub email":"Reset your DriveHub password",
            (otp?"Your verification code is "+value+". Valid for "+otpMinutes+" minutes.":
            "Reset your password within "+resetMinutes+" minutes:\n"+origin+"/reset-password#"+value)
            +"\nIf you did not request this, ignore this email. Never share this message.");
    }
    boolean verify(String email,String code) {
        var u=lock(email);
        if(u==null || !u.pending)return false;
        var rows=db.queryForList("SELECT digest FROM account_challenges WHERE user_id=? AND purpose='VERIFY' AND email=? AND attempts<5 AND expires_at>UTC_TIMESTAMP(6) FOR UPDATE",byte[].class,u.id,u.email);
        if(rows.isEmpty())return false;
        if(!MessageDigest.isEqual(rows.getFirst(),digest("verify:"+u.id+":"+u.email+":"+code))){
            db.update("UPDATE account_challenges SET attempts=attempts+1 WHERE user_id=? AND purpose='VERIFY'",u.id);
            return false; // commit failed attempts
        }
        db.update("DELETE FROM account_challenges WHERE user_id=?",u.id);
        db.update("UPDATE users SET verification='VERIFIED',verified_at=UTC_TIMESTAMP(6) WHERE id=?",u.id);
        delivery.security(u.id,"Email verified");
        return true;
    }
    void reset(String token,String password) {
        byte[] hash=digest("reset:"+token);
        var emails=db.queryForList("SELECT email FROM account_challenges WHERE purpose='RESET' AND digest=?",String.class,hash);
        var u=emails.isEmpty()?null:lock(emails.getFirst());
        if(u==null || db.update("DELETE FROM account_challenges WHERE user_id=? AND email=? AND purpose='RESET' AND digest=? AND expires_at>UTC_TIMESTAMP(6)",u.id,u.email,hash)!=1)
            throw new IdentityFailure(BAD_REQUEST,"INVALID_LINK","Invalid or expired link. Request a new one.");
        replace(u,password,"Password reset");
    }
    void change(CurrentUser actor,String current,String password) {
        var u=lock(actor.email());
        if(u==null || actor.id()!=u.id || !fits(current) || !encoder.matches(current,u.password))
            throw new IdentityFailure(BAD_REQUEST,"INVALID_PASSWORD","Check your current password.");
        replace(u,password,"Password changed");
    }
    static boolean fits(String password) {
        return UTF_8.newEncoder().canEncode(password) && password.getBytes(UTF_8).length<=72 && !password.contains("\0");
    }
    static void policy(String password){
        if(!fits(password)||password.isBlank()||password.codePointCount(0,password.length())<15)
            throw new IdentityFailure(BAD_REQUEST,"VALIDATION_ERROR","Use 15 or more characters within 72 UTF-8 bytes.");
    }
    private void replace(Owner u,String password,String event){
        policy(password);
        if(encoder.matches(password,u.password))throw new IdentityFailure(BAD_REQUEST,"PASSWORD_REUSE","Choose a different password.");
        db.update("UPDATE users SET password_hash=?,security_version=security_version+1,updated_at=UTC_TIMESTAMP(6) WHERE id=?",encoder.encode(password),u.id);
        db.update("DELETE FROM account_challenges WHERE user_id=?",u.id);
        delivery.security(u.id,event);
        if(u.pending)issue(u.email,true);
    }
}
