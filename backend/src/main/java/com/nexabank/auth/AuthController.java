package com.nexabank.auth;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.security.Principal;
import java.time.Duration;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import static com.nexabank.auth.AuthDtos.*;

@RestController
@RequestMapping("/api/v1")
public class AuthController {
    private static final String COOKIE = "__Host-NexaRefresh";
    private final AuthService auth;
    private final PasswordResetService recovery;
    private final EmailVerificationService verification;

    AuthController(AuthService auth, PasswordResetService recovery, EmailVerificationService verification) {
        this.auth = auth;
        this.recovery = recovery;
        this.verification = verification;
    }

    @GetMapping("/auth/csrf")
    public Map<String,String> csrf(CsrfToken token) { return Map.of("token", token.getToken()); }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void register(@Valid @RequestBody Credentials credentials) { auth.register(credentials); }

    @PostMapping("/auth/login")
    public Access login(@Valid @RequestBody Credentials credentials, HttpServletResponse response) {
        return issue(auth.login(credentials), response);
    }

    @PostMapping("/auth/refresh")
    public Access refresh(@CookieValue(name=COOKIE, defaultValue="") String cookie, HttpServletResponse response) {
        return issue(auth.refresh(cookie), response);
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@CookieValue(name=COOKIE, defaultValue="") String cookie, HttpServletResponse response) {
        auth.logout(cookie);
        setCookie(response, "", Duration.ZERO);
    }

    private Access issue(Optional<AuthService.Grant> result, HttpServletResponse response) {
        var grant = result.orElseThrow(() -> new BadCredentialsException("Unauthorized"));
        setCookie(response, grant.refresh(), Duration.ofDays(7));
        return grant.access();
    }

    private void setCookie(HttpServletResponse response, String value, Duration lifetime) {
        var cookie = ResponseCookie.from(COOKIE, value).httpOnly(true).secure(true).path("/")
            .sameSite("Strict").maxAge(lifetime).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    @PostMapping("/auth/verify-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verify(@Valid @RequestBody Proof request) { verification.verify(request.token()); }

    @PostMapping("/auth/resend-verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void resend(@Valid @RequestBody Address request) { verification.send(request.email()); }

    @PostMapping("/auth/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void forgot(@Valid @RequestBody Address request) { recovery.forgot(request.email()); }

    @PostMapping("/auth/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@Valid @RequestBody Reset request) { recovery.reset(request); }

    @GetMapping("/auth/me")
    public Identity me(Principal principal) { return auth.me(principal.getName()); }

    @GetMapping("/admin/me")
    public Identity admin(Principal principal) { return auth.admin(principal.getName()); }

    @GetMapping("/employee/me")
    public Identity employee(Principal principal) { return auth.employee(principal.getName()); }

    @GetMapping("/customer/me")
    public Identity customer(Principal principal) { return auth.customer(principal.getName()); }
}
