package com.twiggy.genie.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.cart.dto.request.AddCartItemRequest;
import com.twiggy.genie.cart.service.CartService;
import com.twiggy.genie.checkout.service.CheckoutService;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.exception.CheckoutConflictException;
import com.twiggy.genie.order.dto.response.CheckoutDetailResponse;
import com.twiggy.genie.repository.OrderItemRepository;
import com.twiggy.genie.repository.RestaurantRepository;
import com.twiggy.genie.repository.DishRepository;
import com.twiggy.genie.support.IntegrationTestSupport;
import com.twiggy.genie.support.IntegrationTestSupport.Session;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class CheckoutOrderIntegrationTest {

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

    private static final Instant NOW = Instant.parse("2026-02-01T10:00:00Z");
    private static final String PREVIEW_URL = "/api/v1/checkout/preview";
    private static final String CONFIRM_URL = "/api/v1/checkout/confirm";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private EntityManager entityManager;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private CartService cartService;
    @Autowired private CheckoutService checkoutService;
    @Autowired private com.twiggy.genie.repository.AppUserRepository appUserRepository;
    @Autowired private com.twiggy.genie.repository.DeliveryAddressRepository deliveryAddressRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private DishRepository dishRepository;

    @MockitoSpyBean private OrderItemRepository orderItemRepository;

    private Session session;
    private UUID addressId;
    private Session otherSession;
    private UUID otherAddressId;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.execute(IntegrationTestSupport.TRUNCATE_ALL_SQL);
        seedCatalog();
        session = IntegrationTestSupport.registerAndLogin(
                mockMvc, objectMapper, "checkout@example.com");
        addressId = createAddress(session.userId(), "1 Main Road");
        otherSession = IntegrationTestSupport.registerAndLogin(
                mockMvc, objectMapper, "other-checkout@example.com");
        otherAddressId = createAddress(otherSession.userId(), "99 Other Road");
    }

    @Test
    @DisplayName("Preview rejects an empty cart")
    void emptyCartPreviewRejected() throws Exception {
        mockMvc.perform(previewRequest(addressId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cart is empty"));
    }

    @Test
    @DisplayName("Preview rejects nonexistent and other-customer addresses")
    void invalidAddressRejected() throws Exception {
        addItem("D0001", 1);

        mockMvc.perform(previewRequest(UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Address not found"));
        mockMvc.perform(previewRequest(otherAddressId))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Preview groups three restaurants with correct fees, tax and totals")
    void multiRestaurantPreview() throws Exception {
        addItem("D0001", 2);
        addItem("D0004", 1);
        addItem("D0008", 1);

        JsonNode data = previewData(addressId);

        assertThat(data.get("restaurantGroups").size()).isEqualTo(3);
        assertGroup(data.get("restaurantGroups").get(0), "R001",
                "500.00", "40.00", "25.00", "565.00");
        assertGroup(data.get("restaurantGroups").get(1), "R002",
                "450.00", "40.00", "22.50", "512.50");
        assertGroup(data.get("restaurantGroups").get(2), "R004",
                "100.00", "40.00", "5.00", "145.00");
        assertThat(data.get("itemTotal").decimalValue()).isEqualByComparingTo("1050.00");
        assertThat(data.get("deliveryFee").decimalValue()).isEqualByComparingTo("120.00");
        assertThat(data.get("taxes").decimalValue()).isEqualByComparingTo("52.50");
        assertThat(data.get("grandTotal").decimalValue()).isEqualByComparingTo("1222.50");
        assertThat(data.get("confirmationRequired").asBoolean()).isFalse();
        assertThat(data.get("confirmationId").asString()).isNotBlank();
        assertThat(data.get("confirmationExpiresAt").asString()).isNotBlank();
        assertThat(data.get("restaurantGroups").get(0).get("items").get(0)
                .get("quantity").asInt()).isEqualTo(2);
        assertThat(data.get("restaurantGroups").get(0).get("items").get(0)
                .get("lineTotal").decimalValue()).isEqualByComparingTo("500.00");
    }

    @Test
    @DisplayName("Tax rounds HALF_UP and confirmation threshold is reported separately")
    void taxRoundingAndConfirmationThreshold() throws Exception {
        jdbcTemplate.update("""
                UPDATE user_profiles SET confirmation_threshold = 100.00
                WHERE user_id = ?
                """, session.userId());
        addItem("D0007", 1);

        JsonNode data = previewData(addressId);

        assertGroup(data.get("restaurantGroups").get(0), "R001",
                "333.33", "40.00", "16.67", "390.00");
        assertThat(data.get("confirmationRequired").asBoolean()).isTrue();
        assertThat(data.get("confirmationId").asString()).isNotBlank();
    }

    @Test
    @DisplayName("Tax is rounded per restaurant group, not on the aggregate")
    void taxRoundedPerRestaurant() throws Exception {
        addItem("D0007", 1);
        addItem("D0010", 1);

        JsonNode data = previewData(addressId);

        assertThat(data.get("restaurantGroups").get(0).get("taxes").decimalValue())
                .isEqualByComparingTo("16.67");
        assertThat(data.get("restaurantGroups").get(1).get("taxes").decimalValue())
                .isEqualByComparingTo("16.67");
        assertThat(data.get("itemTotal").decimalValue()).isEqualByComparingTo("666.66");
        assertThat(data.get("deliveryFee").decimalValue()).isEqualByComparingTo("80.00");
        assertThat(data.get("taxes").decimalValue()).isEqualByComparingTo("33.34");
        assertThat(data.get("grandTotal").decimalValue()).isEqualByComparingTo("780.00");
    }

    @Test
    @DisplayName("A restaurant order preserves multiple item snapshots")
    void restaurantOrderWithMultipleItems() throws Exception {
        addItem("D0001", 1);
        addItem("D0002", 1);

        JsonNode data = confirmData(previewData(addressId));

        assertThat(data.get("orders").size()).isEqualTo(1);
        assertThat(data.get("orders").get(0).get("items").size()).isEqualTo(2);
        assertThat(data.get("orders").get(0).get("itemTotal").decimalValue())
                .isEqualByComparingTo("600.00");
        assertThat(data.get("orders").get(0).get("grandTotal").decimalValue())
                .isEqualByComparingTo("670.00");
    }

    @Test
    @DisplayName("Confirm creates one order per restaurant and completes the cart")
    void successfulMultiRestaurantCheckout() throws Exception {
        addItem("D0001", 2);
        addItem("D0004", 1);
        addItem("D0008", 1);

        JsonNode preview = previewData(addressId);
        JsonNode data = confirmData(preview);

        UUID checkoutId = UUID.fromString(data.get("checkoutId").asString());
        assertThat(data.get("orders").size()).isEqualTo(3);
        Set<String> restaurantIds = new HashSet<>();
        for (JsonNode order : data.get("orders")) {
            restaurantIds.add(order.get("restaurantId").asString());
            assertThat(order.get("items").size()).isEqualTo(1);
            assertThat(order.get("deliveryAddress").get("line1").asString())
                    .isEqualTo("1 Main Road");
            assertThat(order.get("status").asString()).isEqualTo("PLACED");
            assertThat(order.get("paymentStatus").asString()).isEqualTo("NOT_REQUIRED");
            assertThat(order.get("statusHistory").size()).isEqualTo(1);
        }
        assertThat(restaurantIds).containsExactlyInAnyOrder("R001", "R002", "R004");
        assertThat(data.get("itemTotal").decimalValue()).isEqualByComparingTo("1050.00");
        assertThat(data.get("grandTotal").decimalValue()).isEqualByComparingTo("1222.50");

        assertThat(checkoutGroupCount()).isEqualTo(1);
        assertThat(customerOrderCount()).isEqualTo(3);
        assertThat(orderItemCount()).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM carts ORDER BY created_at DESC LIMIT 1", String.class))
                .isEqualTo("CHECKED_OUT");
        assertThat(activeCartCount()).isZero();
        assertThat(cartItemCount()).isEqualTo(3);

        // Later address edits must not rewrite the order snapshot.
        jdbcTemplate.update("UPDATE delivery_addresses SET line1 = 'Changed Road' WHERE id = ?",
                addressId);
        JsonNode detail = getData(authedGet("/api/v1/checkouts/" + checkoutId));
        assertThat(detail.get("orders").get(0).get("deliveryAddress").get("line1").asString())
                .isEqualTo("1 Main Road");
    }

    @Test
    @DisplayName("Price changes after preview invalidate the confirmation")
    void priceChangeAfterPreviewInvalidatesConfirmation() throws Exception {
        addItem("D0001", 1);
        JsonNode preview = previewData(addressId);

        jdbcTemplate.update("UPDATE dishes SET price = 300.00 WHERE id = 'D0001'");

        mockMvc.perform(confirmRequest(preview))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "Order details have changed since preview. Please preview the order again"));

        assertThat(checkoutGroupCount()).isZero();
        assertThat(customerOrderCount()).isZero();
    }

    @Test
    @DisplayName("Unavailable dish and closed restaurant are rejected during checkout")
    void availabilityAndRestaurantStatusRevalidated() throws Exception {
        addItem("D0001", 1);
        jdbcTemplate.update("UPDATE dishes SET is_available = false WHERE id = 'D0001'");
        mockMvc.perform(previewRequest(addressId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Dish is not available"));

        jdbcTemplate.update("UPDATE carts SET status = 'ABANDONED' WHERE status = 'ACTIVE'");
        jdbcTemplate.execute("DELETE FROM cart_items");
        jdbcTemplate.execute("DELETE FROM carts");
        addItem("D0004", 1);
        jdbcTemplate.update("UPDATE restaurants SET is_open = false WHERE id = 'R002'");
        mockMvc.perform(previewRequest(addressId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Restaurant is currently closed"));
    }

    @Test
    @DisplayName("Diet and allergen preferences are revalidated at checkout")
    void dietAndAllergenRevalidated() throws Exception {
        addItem("D0004", 1);
        jdbcTemplate.update(
                "UPDATE user_profiles SET diet_type = 'VEG' WHERE user_id = ?", session.userId());
        mockMvc.perform(previewRequest(addressId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("dietary")));

        jdbcTemplate.update(
                "UPDATE user_profiles SET diet_type = NULL WHERE user_id = ?", session.userId());
        jdbcTemplate.update(
                "INSERT INTO user_allergens (user_id, allergen) VALUES (?, 'shellfish')",
                session.userId());
        mockMvc.perform(previewRequest(addressId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("shellfish")));
    }

    @Test
    @DisplayName("Customer budget is enforced against the combined checkout subtotal")
    void budgetEnforcedAtCheckout() throws Exception {
        addItem("D0001", 1);
        addItem("D0004", 1);
        jdbcTemplate.update(
                "UPDATE user_profiles SET budget_limit = 500.00 WHERE user_id = ?", session.userId());

        mockMvc.perform(previewRequest(addressId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("budget")));
    }

    @Test
    @DisplayName("Missing, invalid, expired, and foreign confirmations are rejected")
    void invalidConfirmationRejected() throws Exception {
        addItem("D0001", 1);
        JsonNode preview = previewData(addressId);

        // Missing confirmationId
        mockMvc.perform(post(CONFIRM_URL)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "addressId", addressId.toString(),
                                "confirm", true))))
                .andExpect(status().isBadRequest());

        // Invalid confirmationId
        mockMvc.perform(post(CONFIRM_URL)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "addressId", addressId.toString(),
                                "confirmationId", UUID.randomUUID().toString(),
                                "confirm", true))))
                .andExpect(status().isConflict());

        // Other user's confirmation
        mockMvc.perform(post(CONFIRM_URL)
                        .header(HttpHeaders.AUTHORIZATION, otherSession.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "addressId", otherAddressId.toString(),
                                "confirmationId", preview.get("confirmationId").asString(),
                                "confirm", true))))
                .andExpect(status().isNotFound());

        // Expired confirmation
        jdbcTemplate.update("""
                UPDATE checkout_confirmations
                SET expires_at = NOW() - INTERVAL '1 minute'
                WHERE confirmation_token_hash IS NOT NULL
                """);
        mockMvc.perform(confirmRequest(preview))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Confirmation has expired"));
    }

    @Test
    @DisplayName("Cart modification after preview invalidates the confirmation")
    void cartModificationAfterPreviewInvalidatesConfirmation() throws Exception {
        addItem("D0001", 1);
        JsonNode preview = previewData(addressId);

        // Modify cart (changes cart version)
        cartService.addItem(session.userId(), new AddCartItemRequest("D0004", 1));

        mockMvc.perform(confirmRequest(preview))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "Cart has changed since preview. Please preview the order again"));

        assertThat(checkoutGroupCount()).isZero();
        assertThat(customerOrderCount()).isZero();
    }

    @Test
    @DisplayName("Reusing a confirmation returns the original checkout without duplicates")
    void duplicateConfirmationReturnsOriginalCheckout() throws Exception {
        addItem("D0001", 1);
        JsonNode preview = previewData(addressId);
        JsonNode first = confirmData(preview);

        JsonNode second = confirmData(preview);
        assertThat(second.get("checkoutId").asString())
                .isEqualTo(first.get("checkoutId").asString());

        assertThat(checkoutGroupCount()).isEqualTo(1);
        assertThat(customerOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Concurrent placement produces exactly one checkout and order set")
    void concurrentPlacementProducesOneCheckout() throws Exception {
        addItem("D0001", 1);
        JsonNode preview = previewData(addressId);
        UUID confirmationId = UUID.fromString(preview.get("confirmationId").asString());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<CheckoutDetailResponse> place = () -> {
            start.await();
            return checkoutService.placeOrder(session.userId(),
                    new com.twiggy.genie.checkout.dto.request.PlaceOrderRequest(
                            addressId, confirmationId, true));
        };
        int successes = 0;
        try {
            Future<CheckoutDetailResponse> first = executor.submit(place);
            Future<CheckoutDetailResponse> second = executor.submit(place);
            start.countDown();
            for (Future<CheckoutDetailResponse> future : List.of(first, second)) {
                try {
                    CheckoutDetailResponse response = future.get(30, TimeUnit.SECONDS);
                    assertThat(response.orders()).hasSize(1);
                    successes++;
                } catch (ExecutionException ex) {
                    assertThat(ex.getCause()).isInstanceOfAny(
                            CheckoutConflictException.class,
                            org.springframework.dao.PessimisticLockingFailureException.class);
                }
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(successes).isGreaterThanOrEqualTo(1);
        assertThat(checkoutGroupCount()).isEqualTo(1);
        assertThat(customerOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Fulfillment failure leaves no partial restaurant orders")
    void failedFulfillmentRollsBackCheckout() throws Exception {
        addItem("D0001", 1);
        addItem("D0004", 1);
        JsonNode preview = previewData(addressId);

        doThrow(new DataIntegrityViolationException("forced order-item failure"))
                .when(orderItemRepository).saveAll(anyList());

        mockMvc.perform(confirmRequest(preview))
                .andExpect(status().isConflict());

        assertThat(checkoutGroupCount()).isZero();
        assertThat(customerOrderCount()).isZero();
        assertThat(orderItemCount()).isZero();
        assertThat(activeCartCount()).isEqualTo(1);
        assertThat(cartItemCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("Order history is paginated and checkout-scoped")
    void orderHistoryPagination() throws Exception {
        addItem("D0001", 1);
        String firstCheckout = confirmData(previewData(addressId)).get("checkoutId").asString();
        Thread.sleep(10);
        addItem("D0004", 1);
        String secondCheckout = confirmData(previewData(addressId)).get("checkoutId").asString();

        JsonNode firstPage = getData(authedGet("/api/v1/orders").param("size", "1"));
        JsonNode secondPage = getData(authedGet("/api/v1/orders")
                .param("size", "1").param("page", "1"));

        assertThat(firstPage.get("totalElements").asLong()).isEqualTo(2);
        assertThat(firstPage.get("content").size()).isEqualTo(1);
        assertThat(firstPage.get("content").get(0).get("checkoutId").asString())
                .isEqualTo(secondCheckout);
        assertThat(secondPage.get("content").size()).isEqualTo(1);
        Set<String> ids = new HashSet<>();
        ids.add(firstPage.get("content").get(0).get("checkoutId").asString());
        ids.add(secondPage.get("content").get(0).get("checkoutId").asString());
        assertThat(ids).containsExactlyInAnyOrder(firstCheckout, secondCheckout);
        assertThat(firstPage.get("content").get(0).get("orders").get(0)
                .get("itemCount").asLong()).isEqualTo(1);
    }

    @Test
    @DisplayName("Order and checkout details enforce ownership")
    void detailOwnership() throws Exception {
        addItem("D0001", 1);
        addItem("D0004", 1);
        JsonNode checkout = confirmData(previewData(addressId));
        String checkoutId = checkout.get("checkoutId").asString();
        String orderId = checkout.get("orders").get(0).get("orderId").asString();

        JsonNode order = getData(authedGet("/api/v1/orders/" + orderId));
        assertThat(order.get("orderId").asString()).isEqualTo(orderId);
        assertThat(order.get("checkoutId").asString()).isEqualTo(checkoutId);
        assertThat(order.get("items").size()).isEqualTo(1);
        assertThat(order.get("deliveryAddress").get("line1").asString()).isEqualTo("1 Main Road");
        assertThat(order.get("statusHistory").get(0).get("toStatus").asString()).isEqualTo("PLACED");

        UUID alphaOrderId = jdbcTemplate.queryForObject("""
                SELECT id FROM customer_orders
                WHERE checkout_group_id = ? AND restaurant_id = 'R001'
                """, UUID.class, UUID.fromString(checkoutId));
        jdbcTemplate.update("UPDATE restaurants SET name = 'Renamed Kitchen' WHERE id = 'R001'");
        JsonNode alphaOrder = getData(authedGet("/api/v1/orders/" + alphaOrderId));
        assertThat(alphaOrder.get("restaurantName").asString()).isEqualTo("Alpha Kitchen");

        mockMvc.perform(get("/api/v1/orders/" + orderId)
                        .header(HttpHeaders.AUTHORIZATION, otherSession.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/checkouts/" + checkoutId)
                        .header(HttpHeaders.AUTHORIZATION, otherSession.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, otherSession.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("Payment-free customer cancellation works without refund")
    void customerCancellationPolicy() throws Exception {
        addItem("D0001", 1);
        addItem("D0004", 1);
        JsonNode checkout = confirmData(previewData(addressId));
        String firstOrder = checkout.get("orders").get(0).get("orderId").asString();
        String secondOrder = checkout.get("orders").get(1).get("orderId").asString();

        mockMvc.perform(post("/api/v1/orders/" + firstOrder + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Changed mind\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.order.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.order.cancelledAt").isNotEmpty())
                .andExpect(jsonPath("$.data.order.statusHistory.length()").value(2))
                .andExpect(jsonPath("$.data.refund").doesNotExist());

        mockMvc.perform(post("/api/v1/orders/" + firstOrder + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict());

        jdbcTemplate.update("UPDATE customer_orders SET status = 'DELIVERED' WHERE id = ?",
                UUID.fromString(secondOrder));
        mockMvc.perform(post("/api/v1/orders/" + secondOrder + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/orders/" + secondOrder + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, otherSession.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Checkout and order endpoints require authentication")
    void unauthenticatedRequestsRejected() throws Exception {
        mockMvc.perform(post(PREVIEW_URL).contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutJson(addressId)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(CONFIRM_URL).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "addressId", addressId.toString(),
                                "confirmationId", UUID.randomUUID().toString(),
                                "confirm", true))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/orders")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/orders/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/checkouts/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/orders/" + UUID.randomUUID() + "/cancel")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    private void assertGroup(JsonNode group, String restaurantId, String itemTotal,
                             String deliveryFee, String taxes, String grandTotal) {
        assertThat(group.get("restaurantId").asString()).isEqualTo(restaurantId);
        assertThat(group.get("itemTotal").decimalValue()).isEqualByComparingTo(itemTotal);
        assertThat(group.get("deliveryFee").decimalValue()).isEqualByComparingTo(deliveryFee);
        assertThat(group.get("taxes").decimalValue()).isEqualByComparingTo(taxes);
        assertThat(group.get("grandTotal").decimalValue()).isEqualByComparingTo(grandTotal);
    }

    private void addItem(String dishId, int quantity) {
        cartService.addItem(session.userId(), new AddCartItemRequest(dishId, quantity));
    }

    private MockHttpServletRequestBuilder previewRequest(UUID address) throws Exception {
        return post(PREVIEW_URL)
                .header(HttpHeaders.AUTHORIZATION, session.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(checkoutJson(address));
    }

    private MockHttpServletRequestBuilder confirmRequest(JsonNode preview) throws Exception {
        return post(CONFIRM_URL)
                .header(HttpHeaders.AUTHORIZATION, session.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "addressId", preview.get("addressId").asString(),
                        "confirmationId", preview.get("confirmationId").asString(),
                        "confirm", true)));
    }

    private JsonNode previewData(UUID address) throws Exception {
        return performData(previewRequest(address));
    }

    private JsonNode confirmData(JsonNode preview) throws Exception {
        return performData(confirmRequest(preview));
    }

    private String checkoutJson(UUID address) throws Exception {
        return objectMapper.writeValueAsString(Map.of("addressId", address.toString()));
    }

    private JsonNode getData(MockHttpServletRequestBuilder request) throws Exception {
        return performData(request.header(HttpHeaders.AUTHORIZATION, session.bearer()));
    }

    private MockHttpServletRequestBuilder authedGet(String path) {
        return get(path).header(HttpHeaders.AUTHORIZATION, session.bearer());
    }

    private JsonNode performData(MockHttpServletRequestBuilder request) throws Exception {
        String body = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(body).get("data");
    }

    private UUID createAddress(UUID userId, String line1) {
        AppUser user = appUserRepository.findById(userId).orElseThrow();
        return deliveryAddressRepository.save(new com.twiggy.genie.entity.DeliveryAddress(
                UUID.randomUUID(), user, "Home", line1, null, "Bangalore", "KA",
                "560001", new BigDecimal("12.971000"), new BigDecimal("77.594000"),
                "+919999999999", true, true, NOW, NOW)).getId();
    }

    private void seedCatalog() {
        Restaurant r1 = restaurantRepository.save(new Restaurant(
                "R001", "Alpha Kitchen", "Bangalore", "Indian", "Description",
                new BigDecimal("12.971000"), new BigDecimal("77.594000"),
                new BigDecimal("4.5"), "09:00-22:00", LocalTime.of(9, 0), LocalTime.of(22, 0),
                false, true, (short) 2, NOW, NOW, NOW));
        Restaurant r2 = restaurantRepository.save(new Restaurant(
                "R002", "Beta Biryani", "Bangalore", "Indian", "Description",
                new BigDecimal("12.972000"), new BigDecimal("77.595000"),
                new BigDecimal("4.2"), "09:00-22:00", LocalTime.of(9, 0), LocalTime.of(22, 0),
                false, true, (short) 2, NOW, NOW, NOW));
        restaurantRepository.save(new Restaurant(
                "R003", "Closed Place", "Bangalore", "Indian", "Description",
                new BigDecimal("12.973000"), new BigDecimal("77.596000"),
                new BigDecimal("4.0"), "09:00-22:00", LocalTime.of(9, 0), LocalTime.of(22, 0),
                false, false, (short) 2, NOW, NOW, NOW));
        Restaurant r4 = restaurantRepository.save(new Restaurant(
                "R004", "Delta Cafe", "Bangalore", "Cafe", "Description",
                new BigDecimal("12.974000"), new BigDecimal("77.597000"),
                new BigDecimal("4.1"), "09:00-22:00", LocalTime.of(9, 0), LocalTime.of(22, 0),
                false, true, (short) 1, NOW, NOW, NOW));

        dishRepository.save(makeDish("D0001", r1, "Paneer Tikka", VegType.VEG, true, 2, "250.00"));
        dishRepository.save(makeDish("D0002", r1, "Veg Wrap", VegType.VEG, true, 1, "350.00"));
        Dish prawn = makeDish("D0004", r2, "Prawn Curry", VegType.NONVEG, true, 3, "450.00");
        prawn.addAllergen(Allergen.SHELLFISH);
        dishRepository.save(prawn);
        dishRepository.save(makeDish("D0007", r1, "Odd Tax Dish", VegType.VEG, true, 1, "333.33"));
        dishRepository.save(makeDish("D0008", r4, "Coffee", VegType.VEG, true, 0, "100.00"));
        dishRepository.save(makeDish("D0010", r4, "Odd Tax Drink", VegType.VEG, true, 0, "333.33"));
    }

    private Dish makeDish(String id, Restaurant restaurant, String name, VegType vegType,
                          boolean isAvailable, int spiceLevel, String price) {
        return new Dish(
                id,
                restaurant,
                name,
                vegType,
                false,
                (short) spiceLevel,
                new BigDecimal(price),
                (short) 20,
                new BigDecimal("4.0"),
                isAvailable,
                NOW,
                NOW,
                NOW);
    }

    private long checkoutGroupCount() {
        return count("SELECT COUNT(*) FROM checkout_groups");
    }

    private long customerOrderCount() {
        return count("SELECT COUNT(*) FROM customer_orders");
    }

    private long orderItemCount() {
        return count("SELECT COUNT(*) FROM order_items");
    }

    private long cartItemCount() {
        return count("SELECT COUNT(*) FROM cart_items");
    }

    private long activeCartCount() {
        return count("SELECT COUNT(*) FROM carts WHERE status = 'ACTIVE'");
    }

    private long count(String sql) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class);
        return value == null ? 0L : value;
    }
}
