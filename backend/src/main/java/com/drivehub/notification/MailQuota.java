package com.drivehub.notification;

import com.drivehub.identity.CurrentUser;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Component
public class MailQuota {
    // An attempt consumes all applicable rolling budgets or none. Failed SMTP attempts still count.
    private static final DefaultRedisScript<Long> RESERVE = new DefaultRedisScript<>("""
        local now = tonumber(redis.call('TIME')[1])
        for i,key in ipairs(KEYS) do
            local window = tonumber(ARGV[2*i])
            redis.call('ZREMRANGEBYSCORE',key,'-inf',now-window)
            if redis.call('ZCARD',key) >= tonumber(ARGV[2*i+1]) then return 0 end
        end
        for i,key in ipairs(KEYS) do
            redis.call('ZADD',key,now,ARGV[1])
            redis.call('EXPIRE',key,ARGV[2*i])
        end
        return 1
        """,Long.class);
    private final StringRedisTemplate redis;
    private final boolean smtp;

    public MailQuota(StringRedisTemplate redis, Environment env) {
        this.redis=redis;
        smtp=!env.matchesProfiles("test") && "SMTP".equalsIgnoreCase(env.getProperty("MAIL_MODE"));
    }

    // Capture only the peer and actor before crossing the asynchronous commit boundary.
    static String peer() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs
                ? attrs.getRequest().getRemoteAddr() : null;
    }

    static Long actor() {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        return auth!=null && auth.getPrincipal() instanceof CurrentUser user ? user.id() : null;
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    public boolean permit(String email,String peer,Long actor) {
        if(!smtp)return true;
        String address=email.strip().toLowerCase(Locale.ROOT);
        if(!address.matches("[^\\s,;<>@]+@[^\\s,;<>@]+\\.[a-z]{2,}")) return false;
        String domain=address.substring(address.indexOf('@')+1);
        if(domain.matches("(.+\\.)?(invalid|test|example|localhost|example\\.(com|net|org))"))return false;
        if(domain.equals("gmail.com") || domain.equals("googlemail.com")){
            address=address.substring(0,address.indexOf('@')).split("\\+",2)[0].replace(".","")+"@gmail.com";
        }
        String recipient=digest(address);
        String prefix="drivehub:{mail}:";
        var keys=new ArrayList<>(List.of(prefix+"day",prefix+"hour",prefix+"recipient:"+recipient,
                prefix+"daily:"+recipient));
        var args=new ArrayList<>(List.of(UUID.randomUUID().toString(),"86400","100","3600","30",
                "600","6","86400","15"));
        if(peer!=null){
            keys.add(prefix+"peer:"+digest(peer));
            args.addAll(List.of("60","10"));
        }
        if(actor!=null){
            keys.add(prefix+"actor:"+actor);
            args.addAll(List.of("3600","20"));
        }
        return Long.valueOf(1).equals(redis.execute(RESERVE,keys,args.toArray()));
    }
}
