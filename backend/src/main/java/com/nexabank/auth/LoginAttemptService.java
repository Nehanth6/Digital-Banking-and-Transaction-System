package com.nexabank.auth;

import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import static com.nexabank.auth.UserRepository.Account;

@Service
public class LoginAttemptService {
    private final JdbcTemplate db;

    public LoginAttemptService(JdbcTemplate db) { this.db = db; }

    boolean record(Account account, boolean matched) {
        String result = "FAILED";
        if (account != null) {
            if (account.locked()) result = "LOCKED";
            else if (!account.active()) result = "INACTIVE";
            else if (!matched) {
                int failures = account.lockedUntil() == null ? account.failures() + 1 : 1;
                db.update("""
                    UPDATE users SET failed_count=?, locked_until=CASE WHEN ? >= 5
                    THEN clock_timestamp()+interval '15 minutes' END WHERE id=?
                    """, failures, failures, account.id());
            } else if (!account.verified()) result = "INACTIVE";
            else {
                result = "SUCCESS";
                db.update("UPDATE users SET failed_count=0,locked_until=null WHERE id=?", account.id());
            }
        }
        db.update("INSERT INTO login_attempts(user_id,result) VALUES (?,?)",
            account == null ? null : account.id(), result);
        return result.equals("SUCCESS");
    }
}
