package com.nexabank.auth;

import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class AuthDtos {
    private AuthDtos() {}

    public record Credentials(@Email @NotBlank @Size(max=254) String email,
                              @NotBlank @Size(max=72) String password) {}
    public record Address(@Email @NotBlank @Size(max=254) String email) {}
    public record Proof(@NotNull @Pattern(regexp="[A-Za-z0-9_-]{43}") String token) {}
    public record Reset(@NotNull @Pattern(regexp="[A-Za-z0-9_-]{43}") String token,
                        @NotBlank @Size(max=72) String password) {}
    public record Identity(UUID id, String email, List<String> roles) {}
    public record Access(String accessToken, int expiresIn, Identity user) {}

    static void validatePassword(String password) {
        if (password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72
                || password.indexOf(0) >= 0 || password.chars().noneMatch(Character::isUpperCase)
                || password.chars().noneMatch(Character::isLowerCase)
                || password.chars().noneMatch(Character::isDigit)
                || password.chars().allMatch(Character::isLetterOrDigit)) {
            throw new IllegalArgumentException("Weak password");
        }
    }
}
