package com.twiggy.genie.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = "twiggy.eval.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class EvalTokenDisabledIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("DB_USERNAME", postgres::getUsername);
        registry.add("DB_PASSWORD", postgres::getPassword);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Test
    @DisplayName("Eval token endpoint is not exposed when eval is disabled")
    void evalToken_disabled() throws Exception {
        mockMvc.perform(post("/api/eval/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "diet", "veg",
                                "allergens", java.util.List.of("PEANUT"),
                                "city", "Bengaluru",
                                "budget", 500))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Eval session endpoint is not exposed when eval is disabled")
    void evalSession_disabled() throws Exception {
        mockMvc.perform(post("/api/eval/session")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "diet", "veg",
                                "allergens", java.util.List.of("PEANUT"),
                                "city", "Bengaluru",
                                "budget", 500))))
                .andExpect(status().isUnauthorized());
    }
}
