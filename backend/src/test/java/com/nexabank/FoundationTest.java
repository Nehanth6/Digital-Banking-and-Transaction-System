package com.nexabank;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class FoundationTest extends DatabaseTest {

    @Test
    void migrationInstallsRoleCatalog(@Autowired JdbcTemplate db) {
        assertThat(db.queryForList("select name from roles", String.class))
            .containsExactlyInAnyOrder("ADMIN", "EMPLOYEE", "CUSTOMER");
    }

    @Test
    void exposesOnlyMinimalReadiness(@Autowired MockMvc mvc) throws Exception {
        mvc.perform(get("/actuator/health/readiness"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"))
            .andExpect(jsonPath("$.components").doesNotExist());
        mvc.perform(get("/actuator/health")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/accounts")).andExpect(status().isUnauthorized());
    }
}
