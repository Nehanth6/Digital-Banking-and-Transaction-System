package com.nexabank.auth;

import java.security.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

public final class Secrets {
    private static final SecureRandom RNG = new SecureRandom();

    private Secrets() {}

    public static String issue() {
        byte[] bytes = new byte[32];
        RNG.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
