package com.twiggy.genie.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.DietType;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.UserProfileRepository;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class EvalTokenIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("DB_USERNAME", postgres::getUsername);
        registry.add("DB_PASSWORD", postgres::getPassword);
    }

    private static final String TRUNCATE_SQL = """
            TRUNCATE TABLE order_item_allergens, order_status_history, order_items,
                customer_orders, cart_items, carts, dish_allergens, dishes, restaurants,
                user_allergens, user_roles, user_profiles, delivery_addresses,
                refresh_tokens, refresh_token_families, dataset_import_runs, app_users,
                checkout_group_item_allergens, checkout_group_items, payment_attempts,
                payment_webhook_events, checkout_groups, refunds,
                restaurant_operators, checkout_confirmations
            CASCADE
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private UserProfileRepository userProfileRepository;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute(TRUNCATE_SQL);
    }

    @Test
    @DisplayName("POST /api/eval/token issues a fresh customer token with persisted preferences")
    void issueEvalToken_success() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/eval/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.status").doesNotExist())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.size()).isEqualTo(1);
        assertThat(body.has("token")).isTrue();
        String token = body.get("token").asString();
        assertThat(token).isNotBlank();

        // Token authenticates against existing protected API
        MvcResult me = mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").isString())
                .andExpect(jsonPath("$.data.id").isString())
                .andReturn();

        UUID userId = UUID.fromString(objectMapper.readTree(me.getResponse().getContentAsString())
                .get("data").get("id").asString());

        var user = appUserRepository.findById(userId).orElseThrow();
        assertThat(user.getStatus().name()).isEqualTo("ACTIVE");

        List<String> roles = jdbcTemplate.queryForList(
                "select role from user_roles where user_id = ?",
                String.class, userId);
        assertThat(roles).containsExactly("ROLE_CUSTOMER");

        List<String> allergens = jdbcTemplate.queryForList(
                "select allergen from user_allergens where user_id = ? order by allergen",
                String.class, userId);
        assertThat(allergens.stream().map(String::toUpperCase).toList())
                .containsExactlyInAnyOrder("PEANUT", "DAIRY");

        var profile = userProfileRepository.findById(userId).orElseThrow();
        assertThat(profile.getDietType()).isEqualTo(DietType.VEG);
        assertThat(profile.getCity()).isEqualTo("Bengaluru");
        assertThat(profile.getBudgetLimit()).isEqualByComparingTo(new BigDecimal("500"));
        assertThat(profile.getConfirmationThreshold()).isEqualByComparingTo(new BigDecimal("2000.00"));
    }

    @Test
    @DisplayName("Each eval token request creates a fresh customer account")
    void issueEvalToken_createsFreshCustomerEachTime() throws Exception {
        String token1 = issueAndGetToken(validRequest());
        String token2 = issueAndGetToken(validRequest());

        assertThat(token1).isNotEqualTo(token2);

        UUID user1 = userIdFromMe(token1);
        UUID user2 = userIdFromMe(token2);
        assertThat(user1).isNotEqualTo(user2);
        assertThat(appUserRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("Eval token supports all required diet values including eggetarian mapping")
    void issueEvalToken_supportsAllDietValues() throws Exception {
        assertDiet("veg", DietType.VEG);
        assertDiet("jain", DietType.JAIN);
        assertDiet("eggetarian", DietType.EGG);
        assertDiet("nonveg", DietType.NONVEG);
        // case-insensitive
        assertDiet("VEG", DietType.VEG);
    }

    @Test
    @DisplayName("Eval token rejects invalid diet")
    void issueEvalToken_invalidDiet_returns400() throws Exception {
        Map<String, Object> request = validRequest();
        request.put("diet", "keto");
        mockMvc.perform(post("/api/eval/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Eval token rejects invalid allergen")
    void issueEvalToken_invalidAllergen_returns400() throws Exception {
        Map<String, Object> request = validRequest();
        request.put("allergens", List.of("PEANUT", "UNKNOWN"));
        mockMvc.perform(post("/api/eval/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Eval token rejects missing required fields")
    void issueEvalToken_missingFields_returns400() throws Exception {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("diet", "veg");
        // missing allergens/city/budget
        mockMvc.perform(post("/api/eval/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Existing customer register/login flow still works")
    void existingAuthRegression() throws Exception {
        Map<String, Object> registration = new LinkedHashMap<>();
        registration.put("email", "normal@example.com");
        registration.put("password", "StrongPassword123!");
        registration.put("displayName", "Normal User");
        registration.put("phone", null);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registration)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.email").value("normal@example.com"));

        Map<String, Object> login = new LinkedHashMap<>();
        login.put("email", "normal@example.com");
        login.put("password", "StrongPassword123!");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(login)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isString())
                .andExpect(jsonPath("$.data.refreshToken").isString());
    }

    private void assertDiet(String dietValue, DietType expected) throws Exception {
        Map<String, Object> request = validRequest();
        request.put("diet", dietValue);
        String token = issueAndGetToken(request);
        UUID userId = userIdFromMe(token);
        var profile = userProfileRepository.findById(userId).orElseThrow();
        assertThat(profile.getDietType()).isEqualTo(expected);
    }

    private String issueAndGetToken(Map<String, Object> request) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/eval/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asString();
    }

    private UUID userIdFromMe(String token) throws Exception {
        MvcResult me = mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(me.getResponse().getContentAsString())
                .get("data").get("id").asString());
    }

    private static Map<String, Object> validRequest() {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("diet", "veg");
        request.put("allergens", List.of("PEANUT", "DAIRY"));
        request.put("city", "Bengaluru");
        request.put("budget", 500);
        return request;
    }
}
