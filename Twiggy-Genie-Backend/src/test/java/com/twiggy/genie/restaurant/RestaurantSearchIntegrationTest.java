package com.twiggy.genie.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.DishRepository;
import com.twiggy.genie.repository.RestaurantRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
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
import org.springframework.security.crypto.password.PasswordEncoder;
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
class RestaurantSearchIntegrationTest {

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

    private static final Instant NOW = Instant.parse("2026-02-01T10:00:00Z");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private DishRepository dishRepository;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private String token;

    @BeforeEach
    void setup() throws Exception {
        jdbcTemplate.execute(TRUNCATE_SQL);
        token = registerAndLogin();
        seed();
    }

    @Test
    @DisplayName("veg filter returns only restaurants with an available VEG dish")
    void vegFilter() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/restaurants")
                        .param("veg", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode content = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("content");
        assertThat(content).hasSize(1);
        assertThat(content.get(0).get("id").asString()).isEqualTo("R100");
    }

    @Test
    @DisplayName("maxEtaMinutes filters by prep time + distance-based travel time")
    void etaFilter() throws Exception {
        // User is at R100 location => distance ~0km, ETA ~= min prep (10) => within 20
        MvcResult near = mockMvc.perform(get("/api/v1/restaurants")
                        .param("maxEtaMinutes", "20")
                        .param("lat", "12.971000")
                        .param("lng", "77.594000")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode nearContent = objectMapper.readTree(near.getResponse().getContentAsString())
                .get("data").get("content");
        assertThat(nearContent).hasSize(1);
        assertThat(nearContent.get(0).get("id").asString()).isEqualTo("R100");

        // Far location with tight ETA should exclude both
        MvcResult far = mockMvc.perform(get("/api/v1/restaurants")
                        .param("maxEtaMinutes", "10")
                        .param("lat", "28.613900")
                        .param("lng", "77.209000")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode farContent = objectMapper.readTree(far.getResponse().getContentAsString())
                .get("data").get("content");
        assertThat(farContent).isEmpty();
    }

    @Test
    @DisplayName("maxEtaMinutes requires lat and lng")
    void etaRequiresLocation() throws Exception {
        mockMvc.perform(get("/api/v1/restaurants")
                        .param("maxEtaMinutes", "30")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("veg=false does not apply vegetarian-only filter")
    void vegFalseDoesNotFilter() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/restaurants")
                        .param("veg", "false")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode content = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("content");
        assertThat(content).hasSize(2);
    }

    @Test
    @DisplayName("ETA filtering preserves pagination metadata")
    void etaFilterPaginationMetadata() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/restaurants")
                        .param("maxEtaMinutes", "500")
                        .param("lat", "12.971000")
                        .param("lng", "77.594000")
                        .param("page", "0")
                        .param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
        assertThat(data.get("content")).hasSize(1);
        assertThat(data.get("totalElements").asInt()).isEqualTo(2);
        assertThat(data.get("totalPages").asInt()).isEqualTo(2);
        assertThat(data.get("first").asBoolean()).isTrue();
        assertThat(data.get("last").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("isOpen filter uses actual opening hours (always-open window treated as open)")
    void isOpenUsesHours() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/restaurants")
                        .param("isOpen", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode content = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("content");
        // Both seeded restaurants have 00:00-00:00 (same-time) treated as always open and is_open=true.
        assertThat(content).hasSize(2);
    }

    private void seed() {
        Restaurant r100 = restaurantRepository.save(new Restaurant(
                "R100", "Veg Place", "Bangalore", "Indian", "Safe description",
                new BigDecimal("12.971000"), new BigDecimal("77.594000"),
                new BigDecimal("4.5"), "00:00-00:00", LocalTime.of(0, 0), LocalTime.of(0, 0),
                false, true, (short) 2, NOW, NOW, NOW));
        Restaurant r200 = restaurantRepository.save(new Restaurant(
                "R200", "NonVeg Place", "Bangalore", "Indian", "Safe description",
                new BigDecimal("12.972000"), new BigDecimal("77.595000"),
                new BigDecimal("4.2"), "00:00-00:00", LocalTime.of(0, 0), LocalTime.of(0, 0),
                false, true, (short) 2, NOW, NOW, NOW));

        dishRepository.save(new Dish("D1001", r100, "Paneer", VegType.VEG, true, (short) 1,
                new BigDecimal("100.00"), (short) 10, new BigDecimal("4.0"), true, NOW, NOW, NOW));
        dishRepository.save(new Dish("D2001", r200, "Chicken", VegType.NONVEG, false, (short) 2,
                new BigDecimal("200.00"), (short) 60, new BigDecimal("4.0"), true, NOW, NOW, NOW));
    }

    private String registerAndLogin() throws Exception {
        String email = "search-test@example.com";
        String password = "StrongPassword123!";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password,
                                "displayName", "Search User"))))
                .andExpect(status().isCreated());
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsString())
                .get("data").get("accessToken").asString();
    }
}
