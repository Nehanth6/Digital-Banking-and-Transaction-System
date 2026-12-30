package com.nexabank.auth;

import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RefreshTokenRepository {
    private final JdbcTemplate db;

    public RefreshTokenRepository(JdbcTemplate db) { this.db = db; }

    record Session(UUID id, UUID family, boolean revoked, boolean expired) {}

    Optional<UUID> owner(String value) {
        return db.queryForList("SELECT user_id FROM refresh_tokens WHERE token_hash=?",
            UUID.class, Secrets.hash(value)).stream().findFirst();
    }

    // Called only after locking the owner, so concurrent rotation sees the committed successor.
    Session current(String value) {
        return db.queryForObject("""
            SELECT id,family_id,revoked_at IS NOT NULL,expires_at <= clock_timestamp()
            FROM refresh_tokens WHERE token_hash=?
            """, (r,i) -> new Session(r.getObject(1, UUID.class), r.getObject(2, UUID.class),
                r.getBoolean(3), r.getBoolean(4)), Secrets.hash(value));
    }

    UUID issue(UUID owner, UUID family, String value, Session previous) {
        UUID id = db.queryForObject("""
            INSERT INTO refresh_tokens(user_id,family_id,token_hash,expires_at)
            VALUES (?,?,?,clock_timestamp()+interval '7 days') RETURNING id
            """, UUID.class, owner, family, Secrets.hash(value));
        if (previous != null) db.update("""
            UPDATE refresh_tokens SET revoked_at=clock_timestamp(),replaced_by=? WHERE id=?
            """, id, previous.id());
        return id;
    }

    void revoke(UUID family) {
        db.update("UPDATE refresh_tokens SET revoked_at=now() WHERE family_id=? AND revoked_at IS NULL", family);
    }

    void revokeAll(UUID user) {
        db.update("UPDATE refresh_tokens SET revoked_at=now() WHERE user_id=? AND revoked_at IS NULL", user);
    }

    public boolean active(UUID user, UUID family) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT FROM refresh_tokens WHERE user_id=? AND family_id=?
            AND revoked_at IS NULL AND expires_at>clock_timestamp())
            """, Boolean.class, user, family));
    }
}
