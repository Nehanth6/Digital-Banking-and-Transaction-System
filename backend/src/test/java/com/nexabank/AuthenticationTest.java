package com.nexabank;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexabank.auth.AuthService;
import jakarta.servlet.http.Cookie;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ActiveProfiles("dev")
@SpringBootTest
@AutoConfigureMockMvc(print = org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
class AuthenticationTest extends DatabaseTest {
    static final String BASE = "/api/v1/auth/";
    static final String REFRESH = "__Host-NexaRefresh";
    static final String CUSTOMER = "customer@nexabank.test";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder encoder;
    @Autowired AuthService service;
    Cookie csrf;
    String token;
    String email = UUID.randomUUID() + "@example.test";

    @BeforeEach
    void bootstrap() throws Exception {
        var response = mvc.perform(get(BASE+"csrf")).andExpect(status().isOk()).andReturn().getResponse();
        csrf = response.getCookie("__Host-NexaCsrf");
        token = mapper.readTree(response.getContentAsString()).get("token").asText();
    }

    ResultActions send(String route, Map<String,String> body, Cookie... extra) throws Exception {
        var request = post(BASE+route).cookie(csrf).header("X-CSRF-TOKEN", token)
            .contentType("application/json").content(mapper.writeValueAsBytes(body));
        if (extra.length > 0) request.cookie(extra);
        return mvc.perform(request);
    }

    Map<String,String> credentials(String address) {
        return Map.of("email", address, "password", PASSWORD);
    }

    String link(String page) throws Exception {
        try (var files = Files.list(Path.of(MAIL))) {
            for (var file : files.toList()) {
                String message = Files.readString(file);
                if (message.contains(email) && message.contains("/"+page+"#"))
                    return message.split("#")[1].trim();
            }
        }
        throw new AssertionError("No sandbox message");
    }

    MockHttpServletResponse login(String address) throws Exception {
        return send("login", credentials(address)).andExpect(status().isOk())
            .andExpect(jsonPath("$.expiresIn").value(900))
            .andExpect(jsonPath("$.user.password").doesNotExist())
            .andExpect(jsonPath("$.refresh").doesNotExist()).andReturn().getResponse();
    }

    String bearer(MockHttpServletResponse response) throws Exception {
        return "Bearer " + mapper.readTree(response.getContentAsString()).get("accessToken").asText();
    }

    @Test
    void registrationAndVerificationAreSingleUseAndCustomerOnly() throws Exception {
        send("register", Map.of("email", email, "password", PASSWORD, "role", "ADMIN"))
            .andExpect(status().isAccepted());
        send("register", credentials(email.toUpperCase(Locale.ROOT))).andExpect(status().isAccepted());
        var hash = db.queryForObject("select password_hash from users where email=?", String.class, email);
        assertThat(encoder.matches(PASSWORD, hash)).isTrue();
        send("login", credentials(email)).andExpect(status().isUnauthorized());
        var proof = Map.of("token", link("verify-email"));
        send("verify-email", proof).andExpect(status().isNoContent());
        send("verify-email", proof).andExpect(status().isBadRequest());
        String access = bearer(login(email));
        mvc.perform(get(BASE+"me").header("Authorization", access))
            .andExpect(status().isOk()).andExpect(jsonPath("$.roles[0]").value("ROLE_CUSTOMER"))
            .andExpect(jsonPath("$.roles.length()").value(1));
    }

    @Test
    void rejectsInvalidEmailAndWeakPasswords() throws Exception {
        send("register", credentials("invalid")).andExpect(status().isBadRequest());
        send("register", Map.of("email", email, "password", "weak")).andExpect(status().isBadRequest());
    }

    @Test
    void badCredentialsLockAndRecover() throws Exception {
        send("register", credentials(email)).andExpect(status().isAccepted());
        send("verify-email", Map.of("token", link("verify-email"))).andExpect(status().isNoContent());
        for (int i=0; i<5; i++)
            send("login", Map.of("email", email, "password", "wrong")).andExpect(status().isUnauthorized());
        send("login", credentials(email)).andExpect(status().isUnauthorized());
        assertThat(db.queryForObject("SELECT locked_until>now() FROM users WHERE email=?", Boolean.class, email)).isTrue();
        db.update("UPDATE users SET locked_until=now()-interval '1 minute' WHERE email=?", email);
        login(email);
        db.update("UPDATE users SET status='SUSPENDED' WHERE email=?", email);
        send("login", credentials(email)).andExpect(status().isUnauthorized());
    }

    @Test
    void reuseRevokesSuccessorAndAccess() throws Exception {
        var initial = login(CUSTOMER);
        Cookie first = initial.getCookie(REFRESH);
        assertThat(first.isHttpOnly() && first.getSecure()).isTrue();
        assertThat(db.queryForObject("SELECT count(*) FROM refresh_tokens WHERE token_hash=?", Integer.class,
            first.getValue())).isZero();
        var rotated = send("refresh", Map.of(), first).andExpect(status().isOk()).andReturn().getResponse();
        var second = rotated.getCookie(REFRESH);
        assertThat(second.getValue()).isNotEqualTo(first.getValue());
        send("refresh", Map.of(), first).andExpect(status().isUnauthorized());
        send("refresh", Map.of(), second).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE+"me").header("Authorization", bearer(rotated))).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRequiresCsrfAndRevokesSession() throws Exception {
        var session = login(CUSTOMER);
        var cookie = session.getCookie(REFRESH);
        for (String path : List.of("refresh","logout","login"))
            mvc.perform(post(BASE+path).cookie(cookie,csrf)).andExpect(status().isForbidden());
        send("logout", Map.of(), cookie).andExpect(status().isNoContent()).andExpect(cookie().maxAge(REFRESH,0));
        send("refresh", Map.of(), cookie).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE+"me").header("Authorization", bearer(session))).andExpect(status().isUnauthorized());
    }

    @Test
    void resetRevokesAllAndConsumesOnce() throws Exception {
        send("forgot-password", Map.of("email",email)).andExpect(status().isAccepted());
        send("register", credentials(email)).andExpect(status().isAccepted());
        send("verify-email", Map.of("token", link("verify-email"))).andExpect(status().isNoContent());
        Cookie a = login(email).getCookie(REFRESH);
        Cookie b = login(email).getCookie(REFRESH);
        send("forgot-password", Map.of("email",email)).andExpect(status().isAccepted());
        var body = Map.of("token",link("reset-password"),"password",PASSWORD+"2");
        send("reset-password", body).andExpect(status().isNoContent());
        send("reset-password", body).andExpect(status().isBadRequest());
        for (Cookie cookie : List.of(a,b))
            send("refresh", Map.of(), cookie).andExpect(status().isUnauthorized());
        send("login", credentials(email)).andExpect(status().isUnauthorized());
        send("login", Map.of("email", email, "password", PASSWORD+"2")).andExpect(status().isOk());
    }

    @Test
    void roleBoundaries() throws Exception {
        mvc.perform(get(BASE+"me")).andExpect(status().isUnauthorized());
        for (String role : List.of("customer","admin","employee")) {
            String access = bearer(login(role+"@nexabank.test"));
            mvc.perform(get("/api/v1/"+role+"/me").header("Authorization", access)).andExpect(status().isOk());
            if (!role.equals("admin"))
                mvc.perform(get("/api/v1/admin/me").header("Authorization",access)).andExpect(status().isForbidden());
        }
    }

    @Test
    @WithMockUser(username=CUSTOMER,roles="CUSTOMER",
        setupBefore=org.springframework.security.test.context.support.TestExecutionEvent.TEST_EXECUTION)
    void serviceDeniesCustomerAdminAccess() {
        assertThatThrownBy(() -> service.admin(CUSTOMER)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void resendLimitedAndExpiredProofRejected() throws Exception {
        send("register", credentials(email)).andExpect(status().isAccepted());
        var first = link("verify-email");
        send("resend-verification", Map.of("email",email)).andExpect(status().isAccepted());
        send("verify-email", Map.of("token",first)).andExpect(status().isBadRequest());
        db.update("UPDATE email_verification_tokens SET expires_at=now() WHERE user_id=(SELECT id FROM users WHERE email=?)", email);
        try (var files = Files.list(Path.of(MAIL))) {
            for (var path : files.toList()) {
                String mail = Files.readString(path);
                if (mail.contains(email)) send("verify-email", Map.of("token",mail.split("#")[1].trim()))
                    .andExpect(status().isBadRequest());
            }
        }
        for (int i=0; i<5; i++)
            send("resend-verification", Map.of("email","unknown@example.test"));
        send("resend-verification", Map.of("email","unknown@example.test")).andExpect(status().isTooManyRequests());
    }

    private ResultActions action(String access, String path, Object body) throws Exception {
        return mvc.perform(post("/api/v1/"+path).cookie(csrf).header("X-CSRF-TOKEN", token)
            .header("Authorization", access).contentType("application/json").content(mapper.writeValueAsBytes(body)));
    }

    private com.fasterxml.jackson.databind.JsonNode dashboard(String access, String path) throws Exception {
        return mapper.readTree(mvc.perform(get("/api/v1/"+path).header("Authorization", access))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @Test
    void accountLifecycleAndOwnership() throws Exception {
        send("register", credentials(email)).andExpect(status().isAccepted());
        send("verify-email", Map.of("token",link("verify-email"))).andExpect(status().isNoContent());
        String customer = bearer(login(email));
        String staff = bearer(login("employee@nexabank.test"));
        String admin = bearer(login("admin@nexabank.test"));
        String home = "customer/accounts";
        var savings = Map.of("type","SAVINGS");
        var yes = Map.of("approve",true);
        var no = Map.of("approve",false);
        var profile = Map.of("fullName","Test Person","birthDate","1990-01-01","phone","1234567890","address","Test Street");
        action(customer,home,savings).andExpect(status().isConflict());
        action(customer,home,Map.of("type","CLEARING")).andExpect(status().isBadRequest());
        action(customer,"customer/profile",profile).andExpect(status().isNoContent());
        String first = dashboard(customer,home).at("/profiles/0/id").asText();
        String review = "employee/profiles/"+first+"/review";
        action(customer,review,yes).andExpect(status().isForbidden());
        action(staff,review,no).andExpect(status().isNoContent());
        action(customer,"customer/profile",profile).andExpect(status().isNoContent());
        action(staff,review,yes).andExpect(status().isConflict());
        String next = dashboard(staff,"employee/reviews").at("/profiles/0/id").asText();
        action(staff,"employee/profiles/"+next+"/review",yes).andExpect(status().isNoContent());
        action(customer,home,savings).andExpect(status().isCreated());
        action(customer,home,savings).andExpect(status().isConflict());
        String id = dashboard(customer,home).at("/accounts/0/id").asText();
        String decide = "employee/accounts/"+id+"/review";
        action(staff,decide,yes).andExpect(status().isNoContent());
        action(staff,decide,no).andExpect(status().isConflict());
        var account = dashboard(customer,home).at("/accounts/0");
        assertThat(account.get("number").asText()).matches("[0-9]{12}");
        assertThat(account.get("balance").asText()).isEqualTo("0.00");
        assertThat(dashboard(bearer(login(CUSTOMER)),home).get("accounts").size()).isZero();
        String change = "admin/accounts/"+id+"/status";
        var suspend = Map.of("status","SUSPENDED","version",1);
        action(staff,change,suspend).andExpect(status().isForbidden());
        action(admin,change,suspend).andExpect(status().isNoContent());
        assertThat(dashboard(customer,home).at("/accounts/0/status").asText()).isEqualTo("SUSPENDED");
        action(admin,change,Map.of("status","ACTIVE","version",1)).andExpect(status().isConflict());
        action(admin,change,Map.of("status","ACTIVE","version",2)).andExpect(status().isNoContent());
        assertThat(dashboard(admin,"admin/accounts").at("/accounts/0/status").asText()).isEqualTo("ACTIVE");
    }
}
