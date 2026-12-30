package com.nexabank.auth;

import java.util.*;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {
    private final JdbcTemplate db;

    public UserRepository(JdbcTemplate db) { this.db = db; }

    public record Account(UUID id, String email, String hash, boolean active, boolean verified,
                          int failures, Instant lockedUntil) {
        public boolean locked() { return lockedUntil != null && lockedUntil.isAfter(Instant.now()); }
        public boolean eligible() { return active && verified && !locked(); }
    }

    Optional<UUID> create(String email, String hash, boolean verified) {
        return db.queryForList("""
            INSERT INTO users(email,password_hash,email_verified_at)
            VALUES (?,?,CASE WHEN ? THEN now() END) ON CONFLICT(email) DO NOTHING RETURNING id
            """, UUID.class, email.toLowerCase(Locale.ROOT), hash, verified).stream().findFirst();
    }

    public Optional<Account> find(String email, boolean lock) {
        return db.query("SELECT * FROM users WHERE email=?" + (lock ? " FOR UPDATE" : ""),
            (r,i) -> new Account(r.getObject("id", UUID.class), r.getString("email"),
                r.getString("password_hash"), "ACTIVE".equals(r.getString("status")),
                r.getTimestamp("email_verified_at") != null, r.getInt("failed_count"),
                r.getTimestamp("locked_until") == null ? null : r.getTimestamp("locked_until").toInstant()),
            email.toLowerCase(Locale.ROOT)).stream().findFirst();
    }

    public String byId(UUID id) {
        return db.queryForObject("SELECT email FROM users WHERE id=?", String.class, id);
    }

    Account lock(UUID id) {
        return find(byId(id), true).orElseThrow();
    }
}
