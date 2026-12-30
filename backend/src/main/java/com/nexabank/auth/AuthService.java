package com.nexabank.auth;

import com.nexabank.security.JwtService;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.nexabank.auth.AuthDtos.*;

@Service
public class AuthService {
    record Grant(Access access, String refresh) {}

    private final UserRepository users;
    private final RoleRepository roles;
    private final LoginAttemptService attempts;
    private final RefreshTokenRepository sessions;
    private final EmailVerificationService verification;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final String dummyHash;

    AuthService(UserRepository users, RoleRepository roles, LoginAttemptService attempts,
                RefreshTokenRepository sessions, EmailVerificationService verification,
                PasswordEncoder encoder, JwtService jwt) {
        this.users = users;
        this.roles = roles;
        this.attempts = attempts;
        this.sessions = sessions;
        this.verification = verification;
        this.encoder = encoder;
        this.jwt = jwt;
        dummyHash = encoder.encode(Secrets.issue());
    }

    @Transactional
    public void register(Credentials credentials) {
        AuthDtos.validatePassword(credentials.password());
        users.create(credentials.email(), encoder.encode(credentials.password()), false).ifPresent(id -> {
            roles.assign(id, "CUSTOMER");
            verification.send(credentials.email());
        });
    }

    // Return empty on denial so failed attempts and family revocations commit before HTTP 401.
    @Transactional
    public Optional<Grant> login(Credentials credentials) {
        var user = users.find(credentials.email(), true).orElse(null);
        boolean matches = encoder.matches(credentials.password(), user == null ? dummyHash : user.hash());
        if (!attempts.record(user, matches)) return Optional.empty();
        return Optional.of(grant(user, UUID.randomUUID(), null));
    }

    @Transactional
    public Optional<Grant> refresh(String value) {
        return sessions.owner(value).flatMap(id -> {
            var user = users.lock(id);
            var previous = sessions.current(value);
            if (previous.revoked() || previous.expired() || !user.eligible()) {
                sessions.revoke(previous.family());
                return Optional.empty();
            }
            return Optional.of(grant(user, previous.family(), previous));
        });
    }

    @Transactional
    public void logout(String value) {
        sessions.owner(value).ifPresent(id -> {
            users.lock(id);
            sessions.revoke(sessions.current(value).family());
        });
    }

    private Grant grant(UserRepository.Account user, UUID family, RefreshTokenRepository.Session previous) {
        String raw = Secrets.issue();
        sessions.issue(user.id(), family, raw, previous);
        return new Grant(new Access(jwt.issue(user.id(), family), JwtService.LIFETIME, identity(user)), raw);
    }

    private Identity identity(UserRepository.Account user) {
        return new Identity(user.id(), user.email(), roles.authorities(user.id()));
    }

    @PreAuthorize("isAuthenticated() and #email == authentication.name")
    public Identity me(String email) { return lookup(email); }

    @PreAuthorize("hasRole('ADMIN') and #email == authentication.name")
    public Identity admin(String email) { return lookup(email); }

    @PreAuthorize("hasRole('EMPLOYEE') and #email == authentication.name")
    public Identity employee(String email) { return lookup(email); }

    @PreAuthorize("hasRole('CUSTOMER') and #email == authentication.name")
    public Identity customer(String email) { return lookup(email); }

    private Identity lookup(String email) { return identity(users.find(email, false).orElseThrow()); }
}
