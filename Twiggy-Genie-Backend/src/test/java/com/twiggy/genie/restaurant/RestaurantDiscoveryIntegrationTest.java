package com.twiggy.genie.restaurant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.enums.UserRole;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.RestaurantRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.Mockito.when;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class RestaurantDiscoveryIntegrationTest {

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
    private static final String RESTAURANTS_URL = "/api/v1/restaurants";
    private static final Instant NOW = Instant.parse("2026-02-01T10:00:00Z");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private Clock clock;

    private String accessToken;

    @BeforeEach
    void setUp() throws Exception {
        when(clock.instant()).thenReturn(Instant.parse("2026-02-01T19:00:00Z"));
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        jdbcTemplate.execute("""
                TRUNCATE TABLE order_item_allergens, order_status_history, order_items,
                    customer_orders, cart_items, carts, dish_allergens, dishes, restaurants,
                    user_allergens, user_roles, user_profiles, delivery_addresses,
                    refresh_tokens, refresh_token_families, dataset_import_runs, app_users
                CASCADE
                """);
        seedRestaurants();
        createCustomer();
        accessToken = loginToken();
    }

    @Test
    @DisplayName("Lists restaurants with stable pagination metadata and default sort")
    void listsWithPaginationAndDefaultSort() throws Exception {
        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("page", "0")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(6))
                .andExpect(jsonPath("$.data.totalPages").value(3))
                .andExpect(jsonPath("$.data.first").value(true))
                .andExpect(jsonPath("$.data.last").value(false))
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.content[0].id").value("R001"))
                .andExpect(jsonPath("$.data.content[0].name").value("Alpha Biryani"))
                .andExpect(jsonPath("$.data.content[0].city").value("Bengaluru"))
                .andExpect(jsonPath("$.data.content[0].cuisine").value("Biryani"))
                .andExpect(jsonPath("$.data.content[0].rating").value(4.8))
                .andExpect(jsonPath("$.data.content[0].priceBand").value(3))
                .andExpect(jsonPath("$.data.content[0].isOpen").value(true))
                .andExpect(jsonPath("$.data.content[0].openHours").value("10:00-23:00"))
                .andExpect(jsonPath("$.data.content[0].openTime").value("10:00:00"))
                .andExpect(jsonPath("$.data.content[0].closeTime").value("23:00:00"))
                .andExpect(jsonPath("$.data.content[0].closesNextDay").value(false))
                .andExpect(jsonPath("$.data.content[1].id").value("R006"))
                .andExpect(jsonPath("$.data.content[0].description").doesNotExist());

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.totalElements").value(6))
                .andExpect(jsonPath("$.data.first").value(false))
                .andExpect(jsonPath("$.data.last").value(false))
                .andExpect(jsonPath("$.data.content[0].id").value("R002"))
                .andExpect(jsonPath("$.data.content[1].id").value("R004"));

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("page", "3")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(3))
                .andExpect(jsonPath("$.data.totalElements").value(6))
                .andExpect(jsonPath("$.data.last").value(true))
                .andExpect(jsonPath("$.data.content.length()").value(0));
    }

    @Test
    @DisplayName("Restaurant details include after-midnight operating hours and DTO-only fields")
    void detailsIncludeOperatingHours() throws Exception {
        mockMvc.perform(get(RESTAURANTS_URL + "/R004")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("R004"))
                .andExpect(jsonPath("$.data.name").value("Delta Curry"))
                .andExpect(jsonPath("$.data.city").value("Bengaluru"))
                .andExpect(jsonPath("$.data.cuisine").value("North Indian"))
                .andExpect(jsonPath("$.data.description").value("Late-night curry house."))
                .andExpect(jsonPath("$.data.rating").value(4.0))
                .andExpect(jsonPath("$.data.priceBand").value(2))
                .andExpect(jsonPath("$.data.isOpen").value(true))
                .andExpect(jsonPath("$.data.openHours").value("18:00-02:00"))
                .andExpect(jsonPath("$.data.openTime").value("18:00:00"))
                .andExpect(jsonPath("$.data.closeTime").value("02:00:00"))
                .andExpect(jsonPath("$.data.closesNextDay").value(true))
                .andExpect(jsonPath("$.data.createdAt").doesNotExist())
                .andExpect(jsonPath("$.data.sourceUpdatedAt").doesNotExist());
    }

    @Test
    @DisplayName("Unknown restaurant ID returns 404")
    void unknownRestaurantReturnsNotFound() throws Exception {
        mockMvc.perform(get(RESTAURANTS_URL + "/R999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Restaurant not found"));
    }

    @Test
    @DisplayName("Name search is case-insensitive, partial and treats wildcards literally")
    void searchesByNameCaseInsensitively() throws Exception {
        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("name", "BIRYANI"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value("R001"));

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("name", "%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("name", "_"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("City and cuisine filters combine and empty results are a valid page")
    void filtersByCityAndCuisine() throws Exception {
        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("city", "Bengaluru"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].id").value("R001"))
                .andExpect(jsonPath("$.data.content[1].id").value("R004"));

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("cuisine", "south indian"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value("R002"));

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("city", "Bengaluru")
                        .param("cuisine", "North Indian"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value("R004"));

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("city", "Atlantis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0))
                .andExpect(jsonPath("$.data.content.length()").value(0));
    }

    @Test
    @DisplayName("Rating and price-band filters apply inclusive bounds")
    void filtersByRatingAndPriceBand() throws Exception {
        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("minRating", "4.5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].id").value("R001"))
                .andExpect(jsonPath("$.data.content[1].id").value("R006"));

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("priceBand", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].id").value("R002"))
                .andExpect(jsonPath("$.data.content[1].id").value("R005"));

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("minRating", "4.0")
                        .param("priceBand", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value("R004"));
    }

    @Test
    @DisplayName("Open and closed filters use the dataset availability flag")
    void filtersByOpenStatus() throws Exception {
        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("isOpen", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].id").value("R006"))
                .andExpect(jsonPath("$.data.content[1].id").value("R003"));

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("isOpen", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(4));
    }

    @Test
    @DisplayName("Sorting is allow-listed, directional and tie-broken by ID")
    void supportsSorting() throws Exception {
        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("sort", "name,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value("R001"))
                .andExpect(jsonPath("$.data.content[1].id").value("R002"))
                .andExpect(jsonPath("$.data.content[2].id").value("R004"))
                .andExpect(jsonPath("$.data.content[3].id").value("R005"))
                .andExpect(jsonPath("$.data.content[4].id").value("R003"))
                .andExpect(jsonPath("$.data.content[5].id").value("R006"));

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("sort", "priceBand,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value("R006"))
                .andExpect(jsonPath("$.data.content[1].id").value("R001"))
                .andExpect(jsonPath("$.data.content[2].id").value("R003"))
                .andExpect(jsonPath("$.data.content[3].id").value("R004"))
                .andExpect(jsonPath("$.data.content[4].id").value("R002"))
                .andExpect(jsonPath("$.data.content[5].id").value("R005"));

        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param("sort", "Rating,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value("R001"));
    }

    @Test
    @DisplayName("Invalid paging, filter values and sort parameters return 400")
    void invalidQueryParametersReturnBadRequest() throws Exception {
        expectBadRequest("page", "-1");
        expectBadRequest("page", "107374183");
        expectBadRequest("size", "0");
        expectBadRequest("size", "51");
        expectBadRequest("priceBand", "5");
        expectBadRequest("minRating", "6");
        expectBadRequest("sort", "unknown");
        expectBadRequest("sort", "rating,sideways");
        expectBadRequest("sort", "rating,desc,extra");
        expectBadRequest("name", "a".repeat(121));
        expectBadRequest("sort", "a".repeat(101));
        expectBadRequest("page", "not-a-number");
    }

    @Test
    @DisplayName("Restaurant endpoints require authentication")
    void unauthorizedAccessIsRejected() throws Exception {
        mockMvc.perform(get(RESTAURANTS_URL))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(RESTAURANTS_URL + "/R001"))
                .andExpect(status().isUnauthorized());
    }

    private void expectBadRequest(String parameter, String value) throws Exception {
        mockMvc.perform(get(RESTAURANTS_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .param(parameter, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    private void seedRestaurants() {
        restaurantRepository.saveAll(List.of(
                restaurant("R001", "Alpha Biryani", "Bengaluru", "Biryani", "4.8", (short) 3,
                        true, "10:00-23:00", LocalTime.of(10, 0), LocalTime.of(23, 0), false),
                restaurant("R002", "Beta Dosa", "Mumbai", "South Indian", "4.2", (short) 1,
                        true, "10:00-23:00", LocalTime.of(10, 0), LocalTime.of(23, 0), false),
                restaurant("R003", "Gamma Wok", "Delhi", "Chinese", "3.5", (short) 2,
                        false, "10:00-23:00", LocalTime.of(10, 0), LocalTime.of(23, 0), false),
                restaurant("R004", "Delta Curry", "Bengaluru", "North Indian", "4.0", (short) 2,
                        true, "18:00-02:00", LocalTime.of(18, 0), LocalTime.of(2, 0), true),
                restaurant("R005", "Epsilon Sweets", "Pune", "Desserts", "3.2", (short) 1,
                        true, "10:00-23:00", LocalTime.of(10, 0), LocalTime.of(23, 0), false),
                restaurant("R006", "Zeta Grill", "Chennai", "Seafood", "4.5", (short) 4,
                        false, "18:00-02:00", LocalTime.of(18, 0), LocalTime.of(2, 0), true)));
    }

    private Restaurant restaurant(String id, String name, String city, String cuisine,
                                  String rating, short priceBand, boolean isOpen,
                                  String openHours, LocalTime openTime, LocalTime closeTime,
                                  boolean closesNextDay) {
        String description = id.equals("R004") ? "Late-night curry house." : "Fresh food in " + city + ".";
        return new Restaurant(
                id, name, city, cuisine, description,
                new BigDecimal("12.971599"), new BigDecimal("77.594566"),
                new BigDecimal(rating), openHours, openTime, closeTime, closesNextDay,
                isOpen, priceBand, null, NOW, NOW);
    }

    private void createCustomer() {
        Instant now = Instant.now();
        AppUser user = new AppUser(
                UUID.randomUUID(),
                "restaurant-user@example.com",
                passwordEncoder.encode(PASSWORD),
                "Restaurant User",
                null,
                AccountStatus.ACTIVE,
                false,
                now,
                now);
        user.addRole(UserRole.ROLE_CUSTOMER);
        appUserRepository.saveAndFlush(user);
    }

    private String loginToken() throws Exception {
        String body = objectMapper.writeValueAsString(
                java.util.Map.of("email", "restaurant-user@example.com", "password", PASSWORD));
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString())
                .get("data").get("accessToken").asString();
    }
}
