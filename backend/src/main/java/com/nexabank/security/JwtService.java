package com.nexabank.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import javax.crypto.spec.SecretKeySpec;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
    public static final int LIFETIME = 900;
    private static final String ISSUER = "nexabank";
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;

    public JwtService(@Value("${JWT_SECRET}") String secret) {
        byte[] bytes = Base64.getDecoder().decode(secret);
        if (bytes.length < 32) throw new IllegalStateException("JWT_SECRET requires at least 32 random bytes");
        var key = new SecretKeySpec(bytes, "HmacSHA256");
        encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        var verifier = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        verifier.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        decoder = verifier;
    }

    public String issue(UUID user, UUID family) {
        return sign(user, family, Instant.now());
    }

    String sign(UUID user, UUID family, Instant now) {
        var claims = JwtClaimsSet.builder().issuer(ISSUER).subject(user.toString())
            .claim("sid", family.toString()).id(UUID.randomUUID().toString())
            .issuedAt(now).expiresAt(now.plusSeconds(LIFETIME)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public Jwt verify(String token) {
        Jwt jwt = decoder.decode(token);
        if (jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(Instant.now())
                || jwt.getSubject() == null || jwt.getClaimAsString("sid") == null)
            throw new BadJwtException("Invalid session");
        return jwt;
    }
}
