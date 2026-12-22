package com.twiggy.genie.dish;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.UserRole;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.repository.AppUserRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class DishDiscoveryIntegrationTest {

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

    private static final String PASSWORD = "StrongPassword123!";
    private static final Instant NOW = Instant.parse("2026-02-01T10:00:00Z");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private EntityManager entityManager;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;

    private String accessToken;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.execute("""
                TRUNCATE TABLE order_item_allergens, order_status_history, order_items,
                    customer_orders, cart_items, carts, dish_allergens, dishes, restaurants,
                    user_allergens, user_roles, user_profiles, delivery_addresses,
                    refresh_tokens, refresh_token_families, dataset_import_runs, app_users
                CASCADE
                """);
        seedData();
        createCustomer();
        accessToken = loginToken();
    }

    @Test
    @DisplayName("Lists dishes for a restaurant with deterministic default ordering")
    void listsDishesForRestaurant() throws Exception {
        mockMvc.perform(authedGet("/api/v1/restaurants/R001/dishes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[0].id").value("D0003"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0001"))
                .andExpect(jsonPath("$.data.content[2].id").value("D0002"))
                .andExpect(jsonPath("$.data.content[0].restaurantId").value("R001"))
                .andExpect(jsonPath("$.data.content[0].allergensDeclared").value(false))
                .andExpect(jsonPath("$.data.content[1].allergens[0]").value("DAIRY"));
    }

    @Test
    @DisplayName("Dish details include restaurant reference, allergens and undeclared status")
    void dishDetails() throws Exception {
        mockMvc.perform(authedGet("/api/v1/dishes/D0001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("D0001"))
                .andExpect(jsonPath("$.data.name").value("Paneer Tikka"))
                .andExpect(jsonPath("$.data.restaurantId").value("R001"))
                .andExpect(jsonPath("$.data.restaurantName").value("Alpha Kitchen"))
                .andExpect(jsonPath("$.data.vegType").value("VEG"))
                .andExpect(jsonPath("$.data.jainFriendly").value(true))
                .andExpect(jsonPath("$.data.spiceLevel").value(2))
                .andExpect(jsonPath("$.data.price").value(250.00))
                .andExpect(jsonPath("$.data.prepMinutes").value(15))
                .andExpect(jsonPath("$.data.rating").value(4.5))
                .andExpect(jsonPath("$.data.isAvailable").value(true))
                .andExpect(jsonPath("$.data.allergens[0]").value("DAIRY"))
                .andExpect(jsonPath("$.data.allergensDeclared").value(true));

        mockMvc.perform(authedGet("/api/v1/dishes/D0002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allergens.length()").value(2))
                .andExpect(jsonPath("$.data.allergens[0]").value("DAIRY"))
                .andExpect(jsonPath("$.data.allergens[1]").value("TREE_NUT"))
                .andExpect(jsonPath("$.data.allergensDeclared").value(true));

        mockMvc.perform(authedGet("/api/v1/dishes/D0003"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allergens.length()").value(0))
                .andExpect(jsonPath("$.data.allergensDeclared").value(false));
    }

    @Test
    @DisplayName("Search by dish name is case-insensitive and partial")
    void searchesByName() throws Exception {
        mockMvc.perform(authedGet("/api/v1/dishes").param("name", "CURRY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value("D0002"));
    }

    @Test
    @DisplayName("Filters by veg type, including NON_VEG alias, and jain-friendly")
    void filtersByVegTypeAndJain() throws Exception {
        mockMvc.perform(authedGet("/api/v1/dishes").param("vegType", "VEG"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[0].id").value("D0003"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0001"))
                .andExpect(jsonPath("$.data.content[2].id").value("D0006"));

        mockMvc.perform(authedGet("/api/v1/dishes").param("vegType", "NON_VEG"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].id").value("D0002"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0004"));

        mockMvc.perform(authedGet("/api/v1/dishes").param("vegType", "EGG"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value("D0005"));

        mockMvc.perform(authedGet("/api/v1/dishes").param("jainFriendly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].id").value("D0003"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0001"));
    }

    @Test
    @DisplayName("Allergen exclusion handles one and multiple allergens conservatively")
    void excludesAllergensConservatively() throws Exception {
        mockMvc.perform(authedGet("/api/v1/dishes").param("excludeAllergens", "dairy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].id").value("D0004"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0005"));

        mockMvc.perform(authedGet("/api/v1/dishes")
                        .param("excludeAllergens", "dairy,shellfish"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value("D0005"));
    }

    @Test
    @DisplayName("Allergen inclusion returns each matching dish once")
    void includesAllergensWithoutDuplicates() throws Exception {
        mockMvc.perform(authedGet("/api/v1/dishes").param("allergens", "dairy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[0].id").value("D0001"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0002"))
                .andExpect(jsonPath("$.data.content[2].id").value("D0006"));

        // D0006 declares both gluten and dairy but must appear only once.
        mockMvc.perform(authedGet("/api/v1/dishes").param("allergens", "gluten,dairy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content.length()").value(3));

        // size < matches forces Spring Data to execute the allergen count query.
        mockMvc.perform(authedGet("/api/v1/dishes")
                        .param("allergens", "dairy").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content.length()").value(2));

        mockMvc.perform(authedGet("/api/v1/dishes")
                        .param("allergens", "dairy").param("excludeAllergens", "gluten"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].id").value("D0001"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0002"));

        // Even when no dish declares peanut, undeclared D0003 is not returned.
        mockMvc.perform(authedGet("/api/v1/dishes").param("excludeAllergens", "peanut"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(5));
    }

    @Test
    @DisplayName("Filters by price range, spice level and availability")
    void filtersByPriceSpiceAndAvailability() throws Exception {
        mockMvc.perform(authedGet("/api/v1/dishes")
                        .param("minPrice", "200").param("maxPrice", "350"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[0].id").value("D0001"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0002"))
                .andExpect(jsonPath("$.data.content[2].id").value("D0005"));

        mockMvc.perform(authedGet("/api/v1/dishes").param("spiceLevel", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value("D0004"));

        mockMvc.perform(authedGet("/api/v1/dishes").param("isAvailable", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value("D0003"));
    }

    @Test
    @DisplayName("Combines filters and rejects a restaurant path/query conflict")
    void combinesFilters() throws Exception {
        mockMvc.perform(authedGet("/api/v1/dishes")
                        .param("restaurantId", "R002")
                        .param("vegType", "VEG")
                        .param("maxPrice", "200")
                        .param("isAvailable", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value("D0006"));

        mockMvc.perform(authedGet("/api/v1/restaurants/R001/dishes")
                        .param("restaurantId", "R002"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Pagination and sorting are deterministic with an ID tie-breaker")
    void paginationAndSorting() throws Exception {
        mockMvc.perform(authedGet("/api/v1/dishes").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value("D0003"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0001"));
        mockMvc.perform(authedGet("/api/v1/dishes").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value("D0002"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0006"));
        mockMvc.perform(authedGet("/api/v1/dishes").param("page", "2").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value("D0004"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0005"));

        mockMvc.perform(authedGet("/api/v1/dishes").param("sort", "price,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value("D0004"))
                .andExpect(jsonPath("$.data.content[1].id").value("D0002"))
                .andExpect(jsonPath("$.data.content[2].id").value("D0001"));

        mockMvc.perform(authedGet("/api/v1/dishes").param("sort", "isavailable,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[5].id").value("D0003"));
    }

    @Test
    @DisplayName("Invalid filter, allergen, price, paging and sort values return 400")
    void invalidParameters() throws Exception {
        expectBadRequest(authedGet("/api/v1/dishes").param("vegType", "INVALID"));
        expectBadRequest(authedGet("/api/v1/dishes").param("allergens", "unicorn"));
        expectBadRequest(authedGet("/api/v1/dishes").param("excludeAllergens", "unicorn"));
        expectBadRequest(authedGet("/api/v1/dishes")
                .param("allergens", "dairy").param("excludeAllergens", "dairy"));
        expectBadRequest(authedGet("/api/v1/dishes")
                .param("minPrice", "500").param("maxPrice", "100"));
        expectBadRequest(authedGet("/api/v1/dishes").param("spiceLevel", "6"));
        expectBadRequest(authedGet("/api/v1/dishes").param("page", "-1"));
        expectBadRequest(authedGet("/api/v1/dishes").param("size", "0"));
        expectBadRequest(authedGet("/api/v1/dishes").param("sort", "unknown"));
        expectBadRequest(authedGet("/api/v1/dishes").param("page", "not-a-number"));
    }

    @Test
    @DisplayName("Unknown restaurant and dish IDs return 404")
    void unknownIds() throws Exception {
        mockMvc.perform(authedGet("/api/v1/restaurants/R999/dishes"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Restaurant not found"));
        mockMvc.perform(authedGet("/api/v1/dishes").param("restaurantId", "R999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Restaurant not found"));
        mockMvc.perform(authedGet("/api/v1/dishes/D9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Dish not found"));
    }

    @Test
    @DisplayName("Dish endpoints require authentication")
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/dishes")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/dishes/D0001")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/restaurants/R001/dishes"))
                .andExpect(status().isUnauthorized());
    }

    private void expectBadRequest(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    private MockHttpServletRequestBuilder authedGet(String url) {
        return get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }

    private void seedData() {
        transactionTemplate.executeWithoutResult(status -> {
            Restaurant alpha = restaurant("R001", "Alpha Kitchen", "Bengaluru",
                    "North Indian", "4.5", "10:00-23:00",
                    LocalTime.of(10, 0), LocalTime.of(23, 0), false, true, (short) 2);
            Restaurant beta = restaurant("R002", "Beta Kitchen", "Mumbai",
                    "Seafood", "4.0", "18:00-02:00",
                    LocalTime.of(18, 0), LocalTime.of(2, 0), true, true, (short) 3);
            entityManager.persist(alpha);
            entityManager.persist(beta);

            entityManager.persist(dish("D0001", alpha, "Paneer Tikka", VegType.VEG,
                    true, (short) 2, "250.00", (short) 15, "4.5", true, Allergen.DAIRY));
            entityManager.persist(dish("D0002", alpha, "Chicken Curry", VegType.NONVEG,
                    false, (short) 4, "350.00", (short) 30, "4.2", true,
                    Allergen.DAIRY, Allergen.TREE_NUT));
            entityManager.persist(dish("D0003", alpha, "Vegan Soup", VegType.VEG,
                    true, (short) 1, "150.00", (short) 10, "4.8", false));
            entityManager.persist(dish("D0004", beta, "Fish Fry", VegType.NONVEG,
                    false, (short) 5, "450.00", (short) 25, "4.0", true, Allergen.SHELLFISH));
            entityManager.persist(dish("D0005", beta, "Egg Fried Rice", VegType.EGG,
                    false, (short) 3, "200.00", (short) 20, "3.8", true,
                    Allergen.EGG, Allergen.SOY));
            entityManager.persist(dish("D0006", beta, "Gluten Bowl", VegType.VEG,
                    false, (short) 2, "180.00", (short) 12, "4.2", true,
                    Allergen.GLUTEN, Allergen.DAIRY));
        });
    }

    private Restaurant restaurant(String id, String name, String city, String cuisine,
                                  String rating, String openHours, LocalTime openTime,
                                  LocalTime closeTime, boolean closesNextDay, boolean isOpen,
                                  short priceBand) {
        return new Restaurant(
                id, name, city, cuisine, name + " description",
                new BigDecimal("12.971599"), new BigDecimal("77.594566"),
                new BigDecimal(rating), openHours, openTime, closeTime, closesNextDay,
                isOpen, priceBand, null, NOW, NOW);
    }

    private Dish dish(String id, Restaurant restaurant, String name, VegType vegType,
                      boolean jainFriendly, short spiceLevel, String price,
                      short prepMinutes, String rating, boolean available,
                      Allergen... allergens) {
        Dish dish = new Dish(
                id, restaurant, name, vegType, jainFriendly, spiceLevel,
                new BigDecimal(price), prepMinutes, new BigDecimal(rating), available,
                null, NOW, NOW);
        for (Allergen allergen : allergens) {
            dish.addAllergen(allergen);
        }
        return dish;
    }

    private void createCustomer() {
        Instant now = Instant.now();
        AppUser user = new AppUser(
                UUID.randomUUID(), "dish-user@example.com", passwordEncoder.encode(PASSWORD),
                "Dish User", null, AccountStatus.ACTIVE, false, now, now);
        user.addRole(UserRole.ROLE_CUSTOMER);
        appUserRepository.saveAndFlush(user);
    }

    private String loginToken() throws Exception {
        String body = objectMapper.writeValueAsString(
                java.util.Map.of("email", "dish-user@example.com", "password", PASSWORD));
        return objectMapper.readTree(mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString())
                .get("data").get("accessToken").asString();
    }
}
