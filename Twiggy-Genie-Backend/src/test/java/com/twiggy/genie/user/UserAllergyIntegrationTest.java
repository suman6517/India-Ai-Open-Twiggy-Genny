package com.twiggy.genie.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.DishRepository;
import com.twiggy.genie.repository.RestaurantRepository;
import com.twiggy.genie.support.IntegrationTestSupport;
import com.twiggy.genie.support.IntegrationTestSupport.Session;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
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
class UserAllergyIntegrationTest {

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

    @BeforeEach
    void clean() {
        jdbcTemplate.execute(TRUNCATE_SQL);
    }

    @Test
    @DisplayName("GET /users/me/allergies returns empty list when no allergies saved")
    void getAllergies_empty() throws Exception {
        Session session = IntegrationTestSupport.registerAndLogin(mockMvc, objectMapper, "empty@example.com");

        mockMvc.perform(get("/api/v1/users/me/allergies")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.allergens").isArray())
                .andExpect(jsonPath("$.data.allergens.length()").value(0));
    }

    @Test
    @DisplayName("PUT /users/me/allergies replaces saved allergies and GET returns them")
    void updateAndGetAllergies() throws Exception {
        Session session = IntegrationTestSupport.registerAndLogin(mockMvc, objectMapper, "allergy@example.com");

        mockMvc.perform(put("/api/v1/users/me/allergies")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "allergens", List.of("PEANUT", "DAIRY", "SHELLFISH")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allergens[0]").value("DAIRY"))
                .andExpect(jsonPath("$.data.allergens[1]").value("PEANUT"))
                .andExpect(jsonPath("$.data.allergens[2]").value("SHELLFISH"));

        mockMvc.perform(get("/api/v1/users/me/allergies")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allergens.length()").value(3))
                .andExpect(jsonPath("$.data.allergens[0]").value("DAIRY"));
    }

    @Test
    @DisplayName("PUT /users/me/allergies with empty list clears saved allergies")
    void clearAllergies() throws Exception {
        Session session = IntegrationTestSupport.registerAndLogin(mockMvc, objectMapper, "clear@example.com");

        updateAllergies(session, List.of("GLUTEN"));

        mockMvc.perform(put("/api/v1/users/me/allergies")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("allergens", List.of()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allergens.length()").value(0));

        assertThat(jdbcTemplate.queryForObject("select count(*) from user_allergens where user_id = ?::uuid", Integer.class, session.userId().toString()))
                .isZero();
    }

    @Test
    @DisplayName("Invalid allergen value is rejected")
    void invalidAllergenRejected() throws Exception {
        Session session = IntegrationTestSupport.registerAndLogin(mockMvc, objectMapper, "invalid@example.com");

        mockMvc.perform(put("/api/v1/users/me/allergies")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allergens\":[\"PEANUT\",\"NOT_REAL\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Duplicate allergen values are rejected")
    void duplicateAllergenRejected() throws Exception {
        Session session = IntegrationTestSupport.registerAndLogin(mockMvc, objectMapper, "dup@example.com");

        mockMvc.perform(put("/api/v1/users/me/allergies")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "allergens", List.of("PEANUT", "PEANUT")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Duplicate allergen")));
    }

    @Test
    @DisplayName("Unauthenticated allergy endpoints are rejected")
    void unauthenticatedRejected() throws Exception {
        mockMvc.perform(get("/api/v1/users/me/allergies"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/users/me/allergies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allergens\":[\"PEANUT\"]}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Allergy data is isolated per authenticated user")
    void crossUserIsolation() throws Exception {
        Session a = IntegrationTestSupport.registerAndLogin(mockMvc, objectMapper, "a@example.com");
        Session b = IntegrationTestSupport.registerAndLogin(mockMvc, objectMapper, "b@example.com");

        updateAllergies(a, List.of("PEANUT"));
        updateAllergies(b, List.of("DAIRY"));

        mockMvc.perform(get("/api/v1/users/me/allergies")
                        .header(HttpHeaders.AUTHORIZATION, a.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allergens[0]").value("PEANUT"))
                .andExpect(jsonPath("$.data.allergens.length()").value(1));

        mockMvc.perform(get("/api/v1/users/me/allergies")
                        .header(HttpHeaders.AUTHORIZATION, b.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allergens[0]").value("DAIRY"))
                .andExpect(jsonPath("$.data.allergens.length()").value(1));
    }

    @Test
    @DisplayName("Allergy update affects subsequent cart eligibility (existing cart not silently bypassed)")
    void allergyUpdateAffectsCartEligibility() throws Exception {
        Session session = IntegrationTestSupport.registerAndLogin(mockMvc, objectMapper, "cart@example.com");
        seedRestaurantAndDishWithPeanut();

        // add item while no allergies
        mockMvc.perform(post("/api/v1/cart/items")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dishId", "D9001", "quantity", 1))))
                .andExpect(status().isOk());

        // now save peanut allergy
        updateAllergies(session, List.of("PEANUT"));

        // updating cart quantity revalidates eligibility and must reject
        String cartBody = mockMvc.perform(get("/api/v1/cart")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String itemId = objectMapper.readTree(cartBody)
                .get("data").get("restaurantGroups").get(0).get("items").get(0).get("itemId").asString();

        mockMvc.perform(put("/api/v1/cart/items/" + itemId)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("quantity", 2))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("allergen")));
    }

    @Test
    @DisplayName("Allergy update affects checkout eligibility")
    void allergyUpdateAffectsCheckoutEligibility() throws Exception {
        Session session = IntegrationTestSupport.registerAndLogin(mockMvc, objectMapper, "checkout@example.com");
        seedRestaurantAndDishWithPeanut();
        UUID addressId = createAddress(session);

        mockMvc.perform(post("/api/v1/cart/items")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dishId", "D9001", "quantity", 1))))
                .andExpect(status().isOk());

        updateAllergies(session, List.of("PEANUT"));

        mockMvc.perform(post("/api/v1/checkout/preview")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("addressId", addressId.toString()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("allergen")));
    }

    private void updateAllergies(Session session, List<String> allergens) throws Exception {
        mockMvc.perform(put("/api/v1/users/me/allergies")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("allergens", allergens))))
                .andExpect(status().isOk());
    }

    private void seedRestaurantAndDishWithPeanut() {
        Restaurant restaurant = restaurantRepository.save(new Restaurant(
                "R900", "Allergy Kitchen", "Bangalore", "Indian", "Description",
                new BigDecimal("12.971000"), new BigDecimal("77.594000"),
                new BigDecimal("4.5"), "00:00-00:00", LocalTime.of(0, 0), LocalTime.of(0, 0),
                false, true, (short) 2, NOW, NOW, NOW));
        Dish dish = new Dish(
                "D9001", restaurant, "Peanut Noodles", VegType.VEG, true, (short) 1,
                new BigDecimal("150.00"), (short) 10, new BigDecimal("4.2"), true, NOW, NOW, NOW);
        dish.addAllergen(Allergen.PEANUT);
        dishRepository.save(dish);
    }

    private UUID createAddress(Session session) throws Exception {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("label", "HOME");
        req.put("line1", "123 Test St");
        req.put("line2", null);
        req.put("city", "Bangalore");
        req.put("state", "KA");
        req.put("postalCode", "560001");
        req.put("lat", 12.971000);
        req.put("lng", 77.594000);
        req.put("contactPhone", "+919999999999");
        req.put("isDefault", true);

        MvcResult result = mockMvc.perform(post("/api/v1/users/me/addresses")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
        return java.util.UUID.fromString(data.get("id").asString());
    }
}
