package com.drivehub.identity;

import static com.drivehub.identity.IdentityDtos.*;
import static org.springframework.http.HttpStatus.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class IdentityService {
    private final Recovery recovery;
    private final Accounts accounts;
    private final Applications applications;
    private final PasswordEncoder passwords;
    private final JwtEncoder encoder;
    private final IdentityMapper mapper;
    private final Tokens tokens;
    private final org.springframework.jdbc.core.JdbcTemplate notices;
    private final String dummyHash;

    IdentityService(Recovery recovery, Accounts accounts, Applications applications, PasswordEncoder passwords,
                    JwtEncoder encoder, IdentityMapper mapper, Tokens tokens, org.springframework.jdbc.core.JdbcTemplate notices) {
        this.recovery=recovery; this.notices=notices;
        this.accounts = accounts;
        this.applications = applications;
        this.passwords = passwords;
        this.encoder = encoder;
        this.mapper = mapper;
        this.tokens = tokens;
        dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public Profile register(Registration input, ApplicationInput vendor) {
        Account account = create(input, Role.CUSTOMER);
        if (vendor != null) apply(account.id, vendor);
        return mapper.profile(principal(account));
    }

    private Account create(Registration input, Role role) {
        Recovery.policy(input.password());
        Account user = new Account();
        user.email = normalize(input.email());
        user.displayName = input.displayName().strip();
        user.passwordHash = passwords.encode(input.password());
        user.roles.add(role);
        user.verification="PENDING";
        user.status = "ACTIVE";
        user.createdAt = user.updatedAt = Instant.now();
        try { accounts.saveAndFlush(user); recovery.issue(user.email,true); return user; }
        catch (DataIntegrityViolationException ex) {
            throw new IdentityFailure(CONFLICT,"EMAIL_UNAVAILABLE","This email is unavailable for registration.");
        }
    }

    @Transactional
    public void bootstrap(Registration input) {
        var existing = accounts.findByEmail(normalize(input.email()));
        if (existing.isEmpty()) create(input, Role.ADMIN);
        else if (!existing.get().roles.contains(Role.ADMIN))
            throw new IllegalStateException("Bootstrap email already belongs to another account.");
    }

    private static String normalize(String email) { return email.strip().toLowerCase(Locale.ROOT); }

    public Session login(Login input) {
        Account user = accounts.findByEmail(normalize(input.email())).orElse(null);
        boolean valid = Recovery.fits(input.password())
                && passwords.matches(input.password(), user == null ? dummyHash : user.passwordHash);
        if (!valid || user == null || !"ACTIVE".equals(user.status))
            throw new IdentityFailure(UNAUTHORIZED,"UNAUTHENTICATED","Invalid email or password.");
        if("PENDING".equals(user.verification)) throw new IdentityFailure(org.springframework.http.HttpStatus.FORBIDDEN,"VERIFY_EMAIL","Verify your email before signing in.");
        var current = principal(user);
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant end = now.plusSeconds(tokens.lifetime);
        var claims = JwtClaimsSet.builder().issuer(Tokens.ISSUER).audience(List.of(Tokens.AUDIENCE))
                .subject(user.id.toString()).issuedAt(now).expiresAt(end)
                .claim("sv",user.securityVersion).claim("roles", current.roles().stream().map(Enum::name).sorted().toList()).build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new Session(token, end, mapper.profile(current));
    }

    public CurrentUser current(long id, Number version) {
        Account user = accounts.findWithRolesById(id).orElseThrow(() -> new BadCredentialsException("Account unavailable"));
        if (!"ACTIVE".equals(user.status)) throw new DisabledException("Account disabled");
        if("PENDING".equals(user.verification)||user.securityVersion!=(version==null?0:version.longValue())) throw new BadCredentialsException("Session expired");
        return principal(user);
    }

    private CurrentUser principal(Account account) {
        var vendor = applications.findByOwnerUserId(account.id);
        Set<Role> roles = new HashSet<>(account.roles);
        if (vendor.isEmpty() || !"APPROVED".equals(vendor.get().approvalStatus)) roles.remove(Role.VENDOR);
        return new CurrentUser(account.id, account.displayName, account.email, Set.copyOf(roles),
                vendor.map(v -> v.id).orElse(null), vendor.map(v -> v.approvalStatus).orElse(null));
    }

    @Transactional
    public VendorView apply(long owner, ApplicationInput input) {
        VendorApplication v = new VendorApplication();
        v.ownerUserId = owner;
        v.businessName = input.businessName().strip();
        v.city = input.city().strip();
        v.approvalStatus = "PENDING";
        try { return view(applications.saveAndFlush(v)); }
        catch (DataIntegrityViolationException ex) {
            throw new IdentityFailure(CONFLICT,"APPLICATION_EXISTS","An application already exists.");
        }
    }

    public VendorView application(long owner) {
        return applications.findByOwnerUserId(owner).map(this::view).orElseThrow(IdentityService::missing);
    }

    public List<VendorView> pending() {
        return applications.findTop100ByApprovalStatusOrderByIdAsc("PENDING").stream().map(this::view).toList();
    }

    @Transactional
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public VendorView decide(long id, long admin, Decision decision) {
        var v = applications.findLockedById(id).orElseThrow(IdentityService::missing);
        if (decision.decision().equals(v.approvalStatus)) return view(v);
        if (!"PENDING".equals(v.approvalStatus)) throw new IdentityFailure(CONFLICT,"INVALID_STATE","Application already decided.");
        v.approvalStatus = decision.decision();
        v.decisionReason = decision.reason().strip();
        v.decidedBy = admin;
        v.decidedAt = Instant.now();
        notices.update("INSERT INTO notifications(recipient_user_id,event_key,message,destination,created_at) VALUES(?,?,?,'/customer',UTC_TIMESTAMP(6))",
                v.ownerUserId,"vendor:"+id,"Vendor application · "+v.approvalStatus);
        if ("APPROVED".equals(v.approvalStatus)) accounts.findById(v.ownerUserId).orElseThrow().roles.add(Role.VENDOR);
        return view(v);
    }

    private VendorView view(VendorApplication v) {
        return new VendorView(v.id.toString(), v.businessName, v.city, v.approvalStatus);
    }
    private static IdentityFailure missing() { return new IdentityFailure(NOT_FOUND,"RESOURCE_NOT_FOUND","Application unavailable."); }
}
