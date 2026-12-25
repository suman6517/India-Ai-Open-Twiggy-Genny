package com.twiggy.genie.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.cart.dto.request.AddCartItemRequest;
import com.twiggy.genie.cart.service.CartService;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.support.IntegrationTestSupport;
import com.twiggy.genie.support.IntegrationTestSupport.Session;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.Mockito.when;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class CartIntegrationTest {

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

    private static final String CART_URL = "/api/v1/cart";
    private static final String ITEMS_URL = CART_URL + "/items";
    private static final Instant NOW = Instant.parse("2026-02-01T10:00:00Z");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private EntityManager entityManager;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private CartService cartService;

    @MockitoBean
    private Clock clock;

    private Session session;

    @BeforeEach
    void setUp() throws Exception {
        // Fixed to 12:00 IST so 09:00-22:00 restaurants are open deterministically.
        when(clock.instant()).thenReturn(Instant.parse("2026-02-01T06:30:00Z"));
        when(clock.getZone()).thenReturn(ZoneOffset.ofHoursMinutes(5, 30));
        jdbcTemplate.execute(IntegrationTestSupport.TRUNCATE_ALL_SQL);
        seedRestaurantsAndDishes();
        session = IntegrationTestSupport.registerAndLogin(
                mockMvc, objectMapper, "cart@example.com");
    }

    @Test
    @DisplayName("Returns an empty cart without creating a database row")
    void emptyCart() throws Exception {
        mockMvc.perform(authedGet(CART_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.id").doesNotExist())
                .andExpect(jsonPath("$.data.restaurantGroups.length()").value(0))
                .andExpect(jsonPath("$.data.totalRestaurants").value(0))
                .andExpect(jsonPath("$.data.subtotal").value(0.00))
                .andExpect(jsonPath("$.data.totalItems").value(0));

        assertThat(cartCount()).isZero();
    }

    @Test
    @DisplayName("Adds a dish and increases quantity for the same dish")
    void addsAndIncreasesQuantity() throws Exception {
        JsonNode first = addItemSuccess("D0001", 2);
        assertThat(first.get("id").asString()).isNotBlank();
        assertThat(first.get("restaurantGroups").get(0).get("restaurantId").asString()).isEqualTo("R001");
        assertThat(first.get("restaurantGroups").get(0).get("restaurantName").asString()).isEqualTo("Alpha Kitchen");
        assertThat(first.get("restaurantGroups").get(0).get("items").size()).isEqualTo(1);
        assertThat(first.get("restaurantGroups").get(0).get("items").get(0).get("quantity").asInt()).isEqualTo(2);
        assertThat(first.get("restaurantGroups").get(0).get("items").get(0).get("unitPrice").decimalValue())
                .isEqualByComparingTo("250.00");
        assertThat(first.get("restaurantGroups").get(0).get("items").get(0).get("subtotal").decimalValue())
                .isEqualByComparingTo("500.00");
        assertThat(first.get("subtotal").decimalValue()).isEqualByComparingTo("500.00");
        assertThat(first.get("totalItems").asLong()).isEqualTo(2);

        JsonNode second = addItemSuccess("D0001", 1);
        assertThat(second.get("restaurantGroups").get(0).get("items").size()).isEqualTo(1);
        assertThat(second.get("restaurantGroups").get(0).get("items").get(0).get("quantity").asInt()).isEqualTo(3);
        assertThat(second.get("restaurantGroups").get(0).get("items").get(0).get("subtotal").decimalValue())
                .isEqualByComparingTo("750.00");
        assertThat(second.get("totalItems").asLong()).isEqualTo(3);
        assertThat(cartItemCount()).isEqualTo(1L);

        mockMvc.perform(authedGet(CART_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(second.get("id").asString()))
                .andExpect(jsonPath("$.data.restaurantGroups[0].restaurantId").value("R001"))
                .andExpect(jsonPath("$.data.restaurantGroups[0].restaurantName").value("Alpha Kitchen"))
                .andExpect(jsonPath("$.data.restaurantGroups[0].items[0].quantity").value(3))
                .andExpect(jsonPath("$.data.subtotal").value(750.00))
                .andExpect(jsonPath("$.data.totalItems").value(3))
                .andExpect(jsonPath("$.data.totalRestaurants").value(1));
    }

    @Test
    @DisplayName("Groups items by restaurant and calculates separate and combined subtotals")
    void calculatesMultiRestaurantTotals() throws Exception {
        // Insert R004 first to prove groups are sorted by restaurant ID, not
        // by insertion order.
        addItemSuccess("D0009", 1);
        addItemSuccess("D0001", 2);
        addItemSuccess("D0002", 1);
        JsonNode cart = addItemSuccess("D0004", 1);

        assertThat(cart.get("restaurantGroups").size()).isEqualTo(3);
        assertThat(cart.get("restaurantGroups").get(0).get("restaurantId").asString())
                .isEqualTo("R001");
        assertThat(cart.get("restaurantGroups").get(0).get("items").size()).isEqualTo(2);
        assertThat(cart.get("restaurantGroups").get(0).get("restaurantSubtotal").decimalValue())
                .isEqualByComparingTo("850.00");
        assertThat(cart.get("restaurantGroups").get(1).get("restaurantId").asString())
                .isEqualTo("R002");
        assertThat(cart.get("restaurantGroups").get(1).get("restaurantSubtotal").decimalValue())
                .isEqualByComparingTo("450.00");
        assertThat(cart.get("restaurantGroups").get(2).get("restaurantId").asString())
                .isEqualTo("R004");
        assertThat(cart.get("restaurantGroups").get(2).get("restaurantSubtotal").decimalValue())
                .isEqualByComparingTo("100.00");
        assertThat(cart.get("subtotal").decimalValue()).isEqualByComparingTo("1400.00");
        assertThat(cart.get("totalItems").asLong()).isEqualTo(5);
        assertThat(cart.get("totalRestaurants").asInt()).isEqualTo(3);

        mockMvc.perform(authedGet(CART_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.restaurantGroups.length()").value(3))
                .andExpect(jsonPath("$.data.restaurantGroups[0].restaurantId").value("R001"))
                .andExpect(jsonPath("$.data.restaurantGroups[0].items.length()").value(2))
                .andExpect(jsonPath("$.data.restaurantGroups[0].restaurantSubtotal").value(850.00))
                .andExpect(jsonPath("$.data.subtotal").value(1400.00));
    }

    @Test
    @DisplayName("Updates quantity and removes an item")
    void updatesAndRemovesItem() throws Exception {
        JsonNode cart = addItemSuccess("D0001", 1);
        String itemId = cart.get("restaurantGroups").get(0).get("items").get(0).get("itemId").asString();

        mockMvc.perform(authedPut(ITEMS_URL + "/" + itemId, Map.of("quantity", 4)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.restaurantGroups[0].items[0].quantity").value(4))
                .andExpect(jsonPath("$.data.restaurantGroups[0].items[0].subtotal").value(1000.00))
                .andExpect(jsonPath("$.data.subtotal").value(1000.00));

        mockMvc.perform(authedDelete(ITEMS_URL + "/" + itemId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.restaurantGroups.length()").value(0))
                .andExpect(jsonPath("$.data.totalRestaurants").value(0))
                .andExpect(jsonPath("$.data.subtotal").value(0.00))
                .andExpect(jsonPath("$.data.totalItems").value(0));

        assertThat(cartItemCount()).isZero();

        mockMvc.perform(authedPut(ITEMS_URL + "/" + itemId, Map.of("quantity", 1)))
                .andExpect(status().isNotFound());
        mockMvc.perform(authedPut(ITEMS_URL + "/not-a-uuid", Map.of("quantity", 1)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Clears the active cart but keeps it ACTIVE")
    void clearsCart() throws Exception {
        addItemSuccess("D0001", 1);
        addItemSuccess("D0004", 1);
        String cartId = jdbcTemplate.queryForObject("SELECT id FROM carts", UUID.class).toString();

        mockMvc.perform(authedDelete(CART_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(cartId))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.restaurantGroups.length()").value(0))
                .andExpect(jsonPath("$.data.totalRestaurants").value(0))
                .andExpect(jsonPath("$.data.subtotal").value(0.00));

        assertThat(cartItemCount()).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM carts", Integer.class))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("Allows dishes from multiple restaurants in one cart")
    void allowsMultipleRestaurants() throws Exception {
        addItemSuccess("D0001", 1);
        addItemSuccess("D0004", 1);
        JsonNode cart = addItemSuccess("D0009", 1);

        assertThat(cart.get("restaurantGroups").size()).isEqualTo(3);
        assertThat(cart.get("subtotal").decimalValue()).isEqualByComparingTo("800.00");
        assertThat(cart.get("totalRestaurants").asInt()).isEqualTo(3);
        assertThat(cartItemCount()).isEqualTo(3L);
        assertThat(cartCount()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Removing a restaurant's last item removes only that group")
    void removingRestaurantGroupDoesNotAffectOthers() throws Exception {
        JsonNode cart = addItemSuccess("D0001", 1);
        String itemId = cart.get("restaurantGroups").get(0).get("items").get(0)
                .get("itemId").asString();
        addItemSuccess("D0004", 1);

        mockMvc.perform(authedDelete(ITEMS_URL + "/" + itemId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.restaurantGroups.length()").value(1))
                .andExpect(jsonPath("$.data.restaurantGroups[0].restaurantId").value("R002"))
                .andExpect(jsonPath("$.data.subtotal").value(450.00))
                .andExpect(jsonPath("$.data.totalRestaurants").value(1));
    }

    @Test
    @DisplayName("Rejects unavailable dishes, closed restaurants and unknown dishes")
    void rejectsUnavailableDishAndClosedRestaurant() throws Exception {
        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D9999", "quantity", 1)))
                .andExpect(status().isNotFound());
        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0003", "quantity", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Dish is not available"));
        assertThat(cartCount()).isZero();

        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0006", "quantity", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Restaurant is currently closed"));
        assertThat(cartCount()).isZero();
    }

    @Test
    @DisplayName("Rejects zero and negative quantities")
    void rejectsNonPositiveQuantities() throws Exception {
        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0001", "quantity", 0)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0001", "quantity", -1)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0001", "quantity", 1000)))
                .andExpect(status().isBadRequest());

        JsonNode cart = addItemSuccess("D0001", 1);
        String itemId = cart.get("restaurantGroups").get(0).get("items").get(0).get("itemId").asString();
        mockMvc.perform(authedPut(ITEMS_URL + "/" + itemId, Map.of("quantity", 0)))
                .andExpect(status().isBadRequest());
        assertThat(cartItemQuantity("D0001")).isEqualTo(1);
    }

    @Test
    @DisplayName("Enforces the saved dietary preference")
    void enforcesDietaryPreference() throws Exception {
        jdbcTemplate.update(
                "UPDATE user_profiles SET diet_type = 'VEG' WHERE user_id = ?",
                session.userId());

        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0002", "quantity", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("dietary")));
        addItemSuccess("D0001", 1);
    }

    @Test
    @DisplayName("Enforces saved allergens and treats undeclared allergen data conservatively")
    void enforcesAllergenRestrictions() throws Exception {
        jdbcTemplate.update(
                "INSERT INTO user_allergens (user_id, allergen) VALUES (?, 'dairy')",
                session.userId());

        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0001", "quantity", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("dairy")));
        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0008", "quantity", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("unavailable")));

        addItemSuccess("D0007", 1);
    }

    @Test
    @DisplayName("Enforces budget without treating confirmation threshold as a cart limit")
    void enforcesBudget() throws Exception {
        jdbcTemplate.update("""
                UPDATE user_profiles
                SET budget_limit = 300.00, confirmation_threshold = 100.00
                WHERE user_id = ?
                """, session.userId());

        addItemSuccess("D0001", 1);

        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0002", "quantity", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("budget")));

        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0001", "quantity", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("budget")));
        assertThat(cartItemQuantity("D0001")).isEqualTo(1);

        String itemId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart_items WHERE dish_id = 'D0001'", UUID.class).toString();
        mockMvc.perform(authedPut(ITEMS_URL + "/" + itemId, Map.of("quantity", 2)))
                .andExpect(status().isConflict());
        assertThat(cartItemQuantity("D0001")).isEqualTo(1);
    }

    @Test
    @DisplayName("Reprices existing items against the current dish price before budget checks")
    void refreshesPriceSnapshot() throws Exception {
        jdbcTemplate.update(
                "UPDATE user_profiles SET budget_limit = 500.00 WHERE user_id = ?",
                session.userId());
        addItemSuccess("D0001", 1);
        jdbcTemplate.update("UPDATE dishes SET price = 400.00 WHERE id = 'D0001'");

        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0001", "quantity", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("budget")));
        assertThat(cartItemQuantity("D0001")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT unit_price_snapshot FROM cart_items WHERE dish_id = 'D0001'",
                BigDecimal.class)).isEqualByComparingTo("250.00");

        jdbcTemplate.update(
                "UPDATE user_profiles SET budget_limit = 1000.00 WHERE user_id = ?",
                session.userId());
        JsonNode cart = addItemSuccess("D0001", 1);
        assertThat(cart.get("restaurantGroups").get(0).get("items").get(0).get("quantity").asInt()).isEqualTo(2);
        assertThat(cart.get("restaurantGroups").get(0).get("items").get(0).get("unitPrice").decimalValue())
                .isEqualByComparingTo("400.00");
        assertThat(cart.get("subtotal").decimalValue()).isEqualByComparingTo("800.00");
    }

    @Test
    @DisplayName("Budget applies to the combined subtotal across restaurant groups")
    void budgetAppliesAcrossRestaurants() throws Exception {
        jdbcTemplate.update(
                "UPDATE user_profiles SET budget_limit = 500.00 WHERE user_id = ?",
                session.userId());
        addItemSuccess("D0001", 1);

        mockMvc.perform(authedPost(ITEMS_URL, Map.of("dishId", "D0004", "quantity", 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value(org.hamcrest.Matchers.containsString("budget")));
        assertThat(cartItemCount()).isEqualTo(1L);
    }

    @Test
    @DisplayName("A customer cannot read or mutate another customer's cart item")
    void crossCustomerAccess() throws Exception {
        JsonNode cart = addItemSuccess("D0001", 1);
        String itemId = cart.get("restaurantGroups").get(0).get("items").get(0).get("itemId").asString();
        Session other = IntegrationTestSupport.registerAndLogin(
                mockMvc, objectMapper, "other-cart@example.com");
        addItemSuccess(other, "D0004", 1);

        mockMvc.perform(put(ITEMS_URL + "/" + itemId)
                        .header(HttpHeaders.AUTHORIZATION, other.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("quantity", 5))))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(ITEMS_URL + "/" + itemId)
                        .header(HttpHeaders.AUTHORIZATION, other.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(CART_URL)
                        .header(HttpHeaders.AUTHORIZATION, other.bearer()))
                .andExpect(status().isOk());
        mockMvc.perform(get(CART_URL)
                        .header(HttpHeaders.AUTHORIZATION, other.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.restaurantGroups.length()").value(0));

        assertThat(cartItemQuantity("D0001")).isEqualTo(1);
    }

    @Test
    @DisplayName("Cart endpoints require authentication")
    void unauthenticatedRequests() throws Exception {
        mockMvc.perform(get(CART_URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(ITEMS_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("dishId", "D0001", "quantity", 1))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(CART_URL)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Concurrent additions to the same cart serialize without lost updates")
    void concurrentAdditionsSerialize() throws Exception {
        addItemSuccess("D0001", 1);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Void> add = () -> {
            start.await();
            cartService.addItem(session.userId(), new AddCartItemRequest("D0001", 1));
            return null;
        };
        try {
            Future<Void> first = executor.submit(add);
            Future<Void> second = executor.submit(add);
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(cartItemQuantity("D0001")).isEqualTo(3);
        assertThat(cartItemCount()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Concurrent first additions create one cart and one item")
    void concurrentFirstAdditionsSerialize() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Void> add = () -> {
            start.await();
            cartService.addItem(session.userId(), new AddCartItemRequest("D0001", 1));
            return null;
        };
        try {
            Future<Void> first = executor.submit(add);
            Future<Void> second = executor.submit(add);
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(cartCount()).isEqualTo(1);
        assertThat(cartItemCount()).isEqualTo(1);
        assertThat(cartItemQuantity("D0001")).isEqualTo(2);
    }

    private JsonNode addItemSuccess(String dishId, int quantity) throws Exception {
        return addItemSuccess(session, dishId, quantity);
    }

    private JsonNode addItemSuccess(Session owner, String dishId, int quantity) throws Exception {
        MvcResult result = mockMvc.perform(post(ITEMS_URL)
                        .header(HttpHeaders.AUTHORIZATION, owner.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("dishId", dishId, "quantity", quantity))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder authedGet(
            String url) {
        return get(url).header(HttpHeaders.AUTHORIZATION, session.bearer());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder authedPost(
            String url, Object body) throws Exception {
        return post(url)
                .header(HttpHeaders.AUTHORIZATION, session.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder authedPut(
            String url, Object body) throws Exception {
        return put(url)
                .header(HttpHeaders.AUTHORIZATION, session.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder authedDelete(
            String url) {
        return delete(url).header(HttpHeaders.AUTHORIZATION, session.bearer());
    }

    private long cartCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM carts", Long.class);
    }

    private long cartItemCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cart_items", Long.class);
    }

    private int cartItemQuantity(String dishId) {
        return jdbcTemplate.queryForObject(
                "SELECT quantity FROM cart_items WHERE dish_id = ?", Integer.class, dishId);
    }

    private void seedRestaurantsAndDishes() {
        transactionTemplate.executeWithoutResult(status -> {
            Restaurant alpha = restaurant("R001", "Alpha Kitchen", true);
            Restaurant beta = restaurant("R002", "Beta Kitchen", true);
            Restaurant closed = restaurant("R003", "Closed Kitchen", false);
            Restaurant gamma = restaurant("R004", "Gamma Cafe", true);
            entityManager.persist(alpha);
            entityManager.persist(beta);
            entityManager.persist(closed);
            entityManager.persist(gamma);

            entityManager.persist(dish("D0001", alpha, "Paneer Tikka", VegType.VEG,
                    true, (short) 2, "250.00", true, Allergen.DAIRY));
            entityManager.persist(dish("D0002", alpha, "Chicken Curry", VegType.NONVEG,
                    false, (short) 4, "350.00", true, Allergen.DAIRY, Allergen.TREE_NUT));
            entityManager.persist(dish("D0003", alpha, "Vegan Soup", VegType.VEG,
                    true, (short) 1, "150.00", false));
            entityManager.persist(dish("D0004", beta, "Fish Fry", VegType.NONVEG,
                    false, (short) 5, "450.00", true, Allergen.SHELLFISH));
            entityManager.persist(dish("D0005", beta, "Egg Rice", VegType.EGG,
                    false, (short) 3, "200.00", true, Allergen.EGG));
            entityManager.persist(dish("D0006", closed, "Closed Special", VegType.VEG,
                    false, (short) 2, "100.00", true));
            entityManager.persist(dish("D0007", alpha, "Gluten Bowl", VegType.VEG,
                    false, (short) 2, "180.00", true, Allergen.GLUTEN));
            entityManager.persist(dish("D0008", alpha, "Mystery Dish", VegType.VEG,
                    false, (short) 2, "120.00", true));
            entityManager.persist(dish("D0009", gamma, "Gamma Salad", VegType.VEG,
                    true, (short) 1, "100.00", true));
        });
    }

    private Restaurant restaurant(String id, String name, boolean isOpen) {
        return new Restaurant(
                id, name, "Bengaluru", "North Indian", name + " description",
                new BigDecimal("12.971599"), new BigDecimal("77.594566"),
                new BigDecimal("4.5"), "10:00-23:00", LocalTime.of(10, 0),
                LocalTime.of(23, 0), false, isOpen, (short) 2, null, NOW, NOW);
    }

    private Dish dish(String id, Restaurant restaurant, String name, VegType vegType,
                      boolean jainFriendly, short spiceLevel, String price,
                      boolean available, Allergen... allergens) {
        Dish dish = new Dish(
                id, restaurant, name, vegType, jainFriendly, spiceLevel,
                new BigDecimal(price), (short) 15, new BigDecimal("4.2"),
                available, null, NOW, NOW);
        for (Allergen allergen : allergens) {
            dish.addAllergen(allergen);
        }
        return dish;
    }
}
