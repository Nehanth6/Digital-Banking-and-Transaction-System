package com.nexabank.auth;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class LoginAttemptServiceTest {
    @Test
    void correctPasswordDoesNotBypassLock() {
        var db = mock(JdbcTemplate.class);
        var user = new UserRepository.Account(UUID.randomUUID(), "x@example.test", "", true,
            true, 5, Instant.now().plusSeconds(300));
        assertThat(new LoginAttemptService(db).record(user, true)).isFalse();
        verify(db).update("INSERT INTO login_attempts(user_id,result) VALUES (?,?)", user.id(), "LOCKED");
        verifyNoMoreInteractions(db);
    }
}
