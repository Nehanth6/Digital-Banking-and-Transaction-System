package com.nexabank.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.nexabank.auth.OneTimeTokens.Purpose.RESET;

@Service
public class PasswordResetService {
    private final UserRepository users;
    private final OneTimeTokens tokens;
    private final RefreshTokenRepository sessions;
    private final PasswordEncoder encoder;
    private final JdbcTemplate db;

    PasswordResetService(UserRepository users, OneTimeTokens tokens, RefreshTokenRepository sessions,
                         PasswordEncoder encoder, JdbcTemplate db) {
        this.users = users;
        this.tokens = tokens;
        this.sessions = sessions;
        this.encoder = encoder;
        this.db = db;
    }

    @Transactional
    public void forgot(String email) {
        users.find(email, true).filter(u -> u.active() && u.verified()).ifPresent(u -> tokens.send(RESET, u));
    }

    @Transactional
    public void reset(AuthDtos.Reset request) {
        AuthDtos.validatePassword(request.password());
        var id = tokens.consume(RESET, request.token());
        db.update("UPDATE users SET password_hash=?,failed_count=0,locked_until=NULL WHERE id=?",
            encoder.encode(request.password()), id);
        sessions.revokeAll(id);
    }
}
