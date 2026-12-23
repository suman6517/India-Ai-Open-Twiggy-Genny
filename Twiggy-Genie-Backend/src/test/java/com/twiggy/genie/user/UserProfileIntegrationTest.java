package com.twiggy.genie.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.support.IntegrationTestSupport;
import com.twiggy.genie.support.IntegrationTestSupport.Session;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class UserProfileIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("DB_USERNAME", postgres::getUsername);
        registry.add("DB_PASSWORD", postgres::getPassword);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    private Session session;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.execute(IntegrationTestSupport.TRUNCATE_ALL_SQL);
        session = IntegrationTestSupport.registerAndLogin(
                mockMvc, objectMapper, "profile@example.com");
    }

    @Test
    @DisplayName("Returns the authenticated user's account summary and preferences")
    void getCurrentProfile() throws Exception {
        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(session.userId().toString()))
                .andExpect(jsonPath("$.data.email").value("profile@example.com"))
                .andExpect(jsonPath("$.data.displayName").value("Test User"))
                .andExpect(jsonPath("$.data.confirmationThreshold").value(2000.00))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.status").doesNotExist());
    }

    @Test
    @DisplayName("Updates permitted preference fields and persists them")
    void updateProfile() throws Exception {
        mockMvc.perform(put("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validProfileBody())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dietType").value("VEG"))
                .andExpect(jsonPath("$.data.city").value("Bengaluru"))
                .andExpect(jsonPath("$.data.budgetLimit").value(500.00))
                .andExpect(jsonPath("$.data.confirmationThreshold").value(2500.00));

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT diet_type, city, budget_limit, confirmation_threshold "
                        + "FROM user_profiles WHERE user_id = ?", session.userId());
        assertThat(row.get("diet_type")).isEqualTo("VEG");
        assertThat(row.get("city")).isEqualTo("Bengaluru");
        assertThat((java.math.BigDecimal) row.get("budget_limit"))
                .isEqualByComparingTo("500.00");
        assertThat((java.math.BigDecimal) row.get("confirmation_threshold"))
                .isEqualByComparingTo("2500.00");
    }

    @Test
    @DisplayName("Attempts to change protected account fields have no effect")
    void protectedFieldsCannotBeModified() throws Exception {
        String originalHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM app_users WHERE id = ?", String.class, session.userId());

        Map<String, Object> body = validProfileBody();
        body.put("role", "ROLE_ADMIN");
        body.put("status", "DISABLED");
        body.put("emailVerified", true);
        body.put("passwordHash", "hacked");
        body.put("displayName", "Hacked");
        body.put("email", "hacked@example.com");

        mockMvc.perform(put("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk());

        Map<String, Object> user = jdbcTemplate.queryForMap(
                "SELECT email, display_name, status, email_verified, password_hash "
                        + "FROM app_users WHERE id = ?", session.userId());
        assertThat(user.get("email")).isEqualTo("profile@example.com");
        assertThat(user.get("display_name")).isEqualTo("Test User");
        assertThat(user.get("status")).isEqualTo("ACTIVE");
        assertThat(user.get("email_verified")).isEqualTo(false);
        assertThat(user.get("password_hash")).isEqualTo(originalHash);
        assertThat(jdbcTemplate.queryForList(
                "SELECT role FROM user_roles WHERE user_id = ?", String.class, session.userId()))
                .containsExactly("ROLE_CUSTOMER");
    }

    @Test
    @DisplayName("Invalid preference values return 400")
    void invalidProfileUpdateReturnsBadRequest() throws Exception {
        expectBadRequest(validProfileBodyWith("confirmationThreshold", -1));
        expectBadRequest(validProfileBodyWith("budgetLimit", -0.01));
        expectBadRequest(validProfileBodyWith("city", "a".repeat(51)));
        expectBadRequest(validProfileBodyWith("dietType", "INVALID"));

        Map<String, Object> missingThreshold = validProfileBody();
        missingThreshold.remove("confirmationThreshold");
        expectBadRequest(missingThreshold);
    }

    @Test
    @DisplayName("Profile endpoints require authentication")
    void unauthenticatedRequestsReturnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validProfileBody())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Missing profile row returns 404")
    void missingProfileReturnsNotFound() throws Exception {
        jdbcTemplate.update("DELETE FROM user_profiles WHERE user_id = ?", session.userId());

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("User profile not found"));
    }

    private void expectBadRequest(Map<String, Object> body) throws Exception {
        mockMvc.perform(put("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    private Map<String, Object> validProfileBody() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("dietType", "VEG");
        body.put("city", "Bengaluru");
        body.put("budgetLimit", 500.00);
        body.put("confirmationThreshold", 2500.00);
        return body;
    }

    private Map<String, Object> validProfileBodyWith(String key, Object value) {
        Map<String, Object> body = validProfileBody();
        body.put(key, value);
        return body;
    }
}
