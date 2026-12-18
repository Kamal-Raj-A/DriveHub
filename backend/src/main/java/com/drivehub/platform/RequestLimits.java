package com.drivehub.platform;

import com.drivehub.identity.CurrentUser;
import jakarta.servlet.http.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import com.drivehub.identity.IdentityFailure;
import org.springframework.http.HttpStatus;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.*;
import org.springframework.web.servlet.config.annotation.*;

@Component
public class RequestLimits implements WebMvcConfigurer,HandlerInterceptor {
    private final StringRedisTemplate redis;
    private final Environment config;
    private static final DefaultRedisScript<Long> LIMIT=new DefaultRedisScript<>("""
        local n=redis.call('INCR',KEYS[1])
        if n==1 then redis.call('EXPIRE',KEYS[1],60) end
        if n>tonumber(ARGV[1]) then return math.max(1,redis.call('TTL',KEYS[1])) end
        return 0
        """,Long.class);
    private final Map<String,Integer> counters=new HashMap<>();
    private long reset;
    private volatile long offlineUntil;
    RequestLimits(StringRedisTemplate redis,Environment config){this.redis=redis;this.config=config;}
    @Override public void addInterceptors(InterceptorRegistry registry){registry.addInterceptor(this).addPathPatterns("/api/v1/**");}

    private synchronized long local(String key,int limit,long now){
        if(now>=reset){counters.clear();reset=now+60000;}
        if(counters.size()>=10000 && !counters.containsKey(key)) return (reset-now+999)/1000;
        return counters.merge(key,1,Integer::sum)>limit?(reset-now+999)/1000:0;
    }
    long retry(String key,int limit){
        long now=System.currentTimeMillis();
        if(now>=offlineUntil) try{
            return redis.execute(LIMIT,List.of("drivehub:limit:"+key),String.valueOf(limit));
        } catch(org.springframework.dao.DataAccessException ex){
            offlineUntil=now+5000;
        }
        return local(key,limit,now);
    }
    // Use the same normalization as account lookup. Never store email addresses in Redis keys.
    public void checkLogin(String email, HttpServletResponse response) {
        checkAccount("login",email,response,config.getProperty("drivehub.limits.login",Integer.class,20));
    }
    public void checkAccount(String action,String email,HttpServletResponse response,int maximum){
        String digest;
        try {
            byte[] bytes = email.strip().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
            digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        long wait = retry(action+":account:"+digest, maximum);
        if (wait > 0) {
            response.setHeader("Retry-After", Long.toString(wait));
            throw new IdentityFailure(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many attempts. Retry shortly.");
        }
    }
    @Override public boolean preHandle(HttpServletRequest req,HttpServletResponse res,Object handler) throws Exception {
        String path=String.valueOf(req.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
        String group=switch(path){
            case "/api/v1/auth/verify","/api/v1/auth/resend","/api/v1/auth/forgot-password","/api/v1/auth/reset-password","/api/v1/me/password" -> "security";
            case "/api/v1/auth/login" -> "login";
            case "/api/v1/auth/register","/api/v1/auth/register/vendor" -> "register";
            case "/api/v1/me/requests","/api/v1/{area:me|vendor}/requests/{id}/decision","/api/v1/vendor/requests/{id}/quote","/api/v1/me/bookings/rentals","/api/v1/me/bookings/services" -> "booking";
            case "/api/v1/me/bookings/{id}/payment-order", "/api/v1/me/bookings/{id}/payment-verification" -> "order";
            default -> path.startsWith("/api/v1/cars") || path.startsWith("/api/v1/services") ||
                    path.startsWith("/api/v1/service-slots") || path.endsWith("/{id}/reviews") ? "catalog":null;
        };
        if(group==null)return true;
        var auth=SecurityContextHolder.getContext().getAuthentication();
        boolean anonymousRoute = group.equals("security") || group.equals("login") || group.equals("register");
        String subject=!anonymousRoute && auth!=null && auth.getPrincipal() instanceof CurrentUser user?"user:"+user.id():"ip:"+req.getRemoteAddr();
        int limit=config.getProperty("drivehub.limits."+group,Integer.class,switch(group){
            case "login" -> 20; case "register" -> 15; case "catalog" -> 180; default -> 30;
        });
        long wait=retry(group+":"+subject,limit);
        if(wait==0)return true;
        res.setStatus(429);res.setHeader("Retry-After",Long.toString(wait));res.setContentType("application/problem+json");
        res.getWriter().write("{\"status\":429,\"code\":\"RATE_LIMITED\",\"detail\":\"Too many requests. Retry in "+wait+" seconds.\"}");
        return false;
    }
}
