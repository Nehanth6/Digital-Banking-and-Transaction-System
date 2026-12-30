package com.nexabank.auth;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RoleRepository {
    private final JdbcTemplate db;

    public RoleRepository(JdbcTemplate db) { this.db = db; }

    void assign(UUID id, String role) {
        if (db.update("INSERT INTO user_roles SELECT ?,id FROM roles WHERE name=?", id, role) != 1)
            throw new IllegalStateException("Missing role");
    }

    public List<String> authorities(UUID id) {
        return db.queryForList("""
            SELECT 'ROLE_' || name FROM roles JOIN user_roles ON roles.id=role_id
            WHERE user_id=? ORDER BY name
            """, String.class, id);
    }
}
