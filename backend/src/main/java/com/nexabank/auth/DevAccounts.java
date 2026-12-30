package com.nexabank.auth;

import org.springframework.boot.*;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.Locale;

@Component
@Profile("dev")
class DevAccounts implements ApplicationRunner {
    private final Environment env;
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;

    DevAccounts(Environment env, UserRepository users, RoleRepository roles, PasswordEncoder encoder) {
        this.env = env;
        this.users = users;
        this.roles = roles;
        this.encoder = encoder;
    }

    @Transactional
    public void run(ApplicationArguments args) {
        for (String role : new String[]{"CUSTOMER", "EMPLOYEE", "ADMIN"}) {
            String password = env.getRequiredProperty("DEMO_" + role + "_PASSWORD");
            AuthDtos.validatePassword(password);
            String email = role.toLowerCase(Locale.ROOT) + "@nexabank.test";
            users.create(email, encoder.encode(password), true).ifPresent(id -> roles.assign(id, role));
        }
    }
}
