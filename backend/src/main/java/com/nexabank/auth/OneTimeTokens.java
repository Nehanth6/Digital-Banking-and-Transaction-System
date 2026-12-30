package com.nexabank.auth;

import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class OneTimeTokens {
    enum Purpose {
        VERIFY("email_verification_tokens", "verify-email", 1440),
        RESET("password_reset_tokens", "reset-password", 20);

        final String table, page;
        final int minutes;
        Purpose(String table, String page, int minutes) {
            this.table = table;
            this.page = page;
            this.minutes = minutes;
        }
    }

    private final JdbcTemplate db;
    private final UserRepository users;
    private final ApplicationEventPublisher events;

    OneTimeTokens(JdbcTemplate db, UserRepository users, ApplicationEventPublisher events) {
        this.db = db;
        this.users = users;
        this.events = events;
    }

    // Table identifiers come exclusively from Purpose. All request data is bound.
    void send(Purpose purpose, UserRepository.Account user) {
        String raw = Secrets.issue();
        db.update("UPDATE " + purpose.table + " SET used_at=now() WHERE user_id=? AND used_at IS NULL", user.id());
        db.update("INSERT INTO " + purpose.table +
            "(user_id,token_hash,expires_at) VALUES (?,?,clock_timestamp()+? * interval '1 minute')",
            user.id(), Secrets.hash(raw), purpose.minutes);
        events.publishEvent(new MailSandbox.Letter(user.email(), purpose.page, raw));
    }

    UUID consume(Purpose purpose, String raw) {
        String digest = Secrets.hash(raw);
        UUID id = db.queryForList("SELECT user_id FROM " + purpose.table + " WHERE token_hash=?",
            UUID.class, digest).stream().findFirst().orElseThrow(IllegalArgumentException::new);
        if (!users.lock(id).active() || db.update("UPDATE " + purpose.table +
                " SET used_at=now() WHERE token_hash=? AND used_at IS NULL AND expires_at>clock_timestamp()",
                digest) != 1) throw new IllegalArgumentException();
        return id;
    }
}
