package com.nexabank.security;

import java.util.*;
import java.time.Instant;
import com.nexabank.auth.Secrets;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;
import static org.assertj.core.api.Assertions.*;

class JwtServiceTest {
    private JwtService service() {
        return new JwtService(Base64.getEncoder().encodeToString(Secrets.issue().getBytes()));
    }

    @Test
    void rejectsExpiredAccessEvenWithinDefaultClockSkew() {
        var jwt = service();
        var expired = jwt.sign(UUID.randomUUID(), UUID.randomUUID(), Instant.now().minusSeconds(902));
        assertThatThrownBy(() -> jwt.verify(expired)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsOtherSigningKey() {
        var jwt = service();
        var token = service().issue(UUID.randomUUID(), UUID.randomUUID());
        assertThatThrownBy(() -> jwt.verify(token)).isInstanceOf(JwtException.class);
    }
}
