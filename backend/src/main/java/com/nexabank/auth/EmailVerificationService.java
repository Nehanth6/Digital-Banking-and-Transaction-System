package com.nexabank.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.nexabank.auth.OneTimeTokens.Purpose.VERIFY;

@Service
public class EmailVerificationService {
    private final OneTimeTokens tokens;
    private final UserRepository users;
    private final JdbcTemplate db;

    EmailVerificationService(OneTimeTokens tokens, UserRepository users, JdbcTemplate db) {
        this.tokens = tokens;
        this.users = users;
        this.db = db;
    }

    @Transactional
    public void send(String email) {
        users.find(email, true).filter(u -> u.active() && !u.verified()).ifPresent(u -> tokens.send(VERIFY, u));
    }

    @Transactional
    public void verify(String raw) {
        db.update("UPDATE users SET email_verified_at=now() WHERE id=?", tokens.consume(VERIFY, raw));
    }
}
