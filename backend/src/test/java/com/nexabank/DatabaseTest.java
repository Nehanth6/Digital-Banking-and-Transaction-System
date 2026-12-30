package com.nexabank;

import com.nexabank.auth.Secrets;
import java.util.Base64;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

abstract class DatabaseTest {
    static final String KEY = Base64.getEncoder().encodeToString(Secrets.issue().getBytes());
    static final String PASSWORD = "Test!" + Secrets.issue() + "7aB";
    static final String MAIL = "target/sandbox-" + Secrets.issue();
    private static PostgreSQLContainer<?> postgres;

    @DynamicPropertySource
    static synchronized void database(DynamicPropertyRegistry properties) {
        properties.add("JWT_SECRET", () -> KEY);
        properties.add("SANDBOX_DIR", () -> MAIL);
        for (String role : new String[]{"ADMIN","CUSTOMER","EMPLOYEE"})
            properties.add("DEMO_" + role + "_PASSWORD", () -> PASSWORD);
        if (System.getenv("NEXA_TEST_URL") == null) {
            if (postgres == null) {
                postgres = new PostgreSQLContainer<>("postgres:17-alpine");
                postgres.start();
            }
            properties.add("spring.datasource.url", postgres::getJdbcUrl);
            properties.add("spring.datasource.username", postgres::getUsername);
            properties.add("spring.datasource.password", postgres::getPassword);
        } else {
            properties.add("spring.datasource.url", () -> System.getenv("NEXA_TEST_URL"));
            properties.add("spring.datasource.username", () -> System.getenv("NEXA_TEST_USER"));
            properties.add("spring.datasource.password", () -> System.getenv("NEXA_TEST_PASSWORD"));
        }
    }
}
