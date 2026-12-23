package com.twiggy.genie.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.cart.dto.request.AddCartItemRequest;
import com.twiggy.genie.cart.service.CartService;
import com.twiggy.genie.checkout.service.CheckoutService;
import com.twiggy.genie.config.RazorpayProperties;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.DeliveryAddress;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.exception.CheckoutConflictException;
import com.twiggy.genie.payment.RazorpayClient;
import com.twiggy.genie.payment.RazorpayClient.RazorpayOrder;
import com.twiggy.genie.payment.RazorpayClient.RazorpayPayment;
import com.twiggy.genie.payment.RazorpayClient.RazorpayRefund;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.order.dto.response.CheckoutDetailResponse;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.DeliveryAddressRepository;
import com.twiggy.genie.repository.OrderItemRepository;
import com.twiggy.genie.support.IntegrationTestSupport;
import com.twiggy.genie.support.IntegrationTestSupport.Session;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.HexFormat;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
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
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private DeliveryAddressRepository deliveryAddressRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @MockitoSpyBean private OrderItemRepository orderItemRepository;
    @MockitoBean private RazorpayClient razorpayClient;
    @Autowired private RazorpayProperties razorpayProperties;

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
        doAnswer(invocation -> new RazorpayRefund(
                "rfnd_test_" + UUID.randomUUID(),
                invocation.getArgument(0),
                ((Number) invocation.getArgument(1)).longValue(),
                "INR",
                "pending"))
                .when(razorpayClient)
                .createRefund(anyString(), anyLong(), anyString(), anyString());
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
        mockMvc.perform(confirmRequest(otherAddressId))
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

        JsonNode data = confirmData(addressId);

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

        JsonNode data = confirmData(addressId);

        UUID checkoutId = UUID.fromString(data.get("checkoutId").asString());
        assertThat(data.get("orders").size()).isEqualTo(3);
        Set<String> restaurantIds = new HashSet<>();
        for (JsonNode order : data.get("orders")) {
            restaurantIds.add(order.get("restaurantId").asString());
            assertThat(order.get("items").size()).isEqualTo(1);
            assertThat(order.get("deliveryAddress").get("line1").asString())
                    .isEqualTo("1 Main Road");
            assertThat(order.get("status").asString()).isEqualTo("PLACED");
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
    @DisplayName("Confirm uses current dish prices rather than stale cart snapshots")
    void confirmUsesCurrentPrices() throws Exception {
        addItem("D0001", 1);
        jdbcTemplate.update("UPDATE dishes SET price = 300.00 WHERE id = 'D0001'");

        JsonNode preview = previewData(addressId);
        assertGroup(preview.get("restaurantGroups").get(0), "R001",
                "300.00", "40.00", "15.00", "355.00");

        JsonNode data = confirmData(addressId);
        JsonNode order = data.get("orders").get(0);
        assertThat(order.get("itemTotal").decimalValue()).isEqualByComparingTo("300.00");
        assertThat(order.get("grandTotal").decimalValue()).isEqualByComparingTo("355.00");
        assertThat(order.get("items").get(0).get("unitPrice").decimalValue())
                .isEqualByComparingTo("300.00");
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
        jdbcTemplate.update("UPDATE cart_items SET cart_id = cart_id");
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
    @DisplayName("A second confirmation for the same cart creates no duplicate orders")
    void duplicateConfirmationPrevented() throws Exception {
        addItem("D0001", 1);
        confirmData(addressId);

        mockMvc.perform(confirmRequest(addressId))
                .andExpect(status().isConflict());

        assertThat(checkoutGroupCount()).isEqualTo(1);
        assertThat(customerOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Concurrent confirmations produce exactly one checkout")
    void concurrentConfirmationsProduceOneCheckout() throws Exception {
        addItem("D0001", 1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<CheckoutDetailResponse> confirm = () -> {
            start.await();
            return checkoutService.confirm(session.userId(), addressId);
        };
        int successes = 0;
        int failures = 0;
        try {
            Future<CheckoutDetailResponse> first = executor.submit(confirm);
            Future<CheckoutDetailResponse> second = executor.submit(confirm);
            start.countDown();
            for (Future<CheckoutDetailResponse> future : List.of(first, second)) {
                try {
                    future.get(30, TimeUnit.SECONDS);
                    successes++;
                } catch (ExecutionException ex) {
                    assertThat(ex.getCause()).isInstanceOf(CheckoutConflictException.class);
                    failures++;
                }
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(successes).isEqualTo(1);
        assertThat(failures).isEqualTo(1);
        assertThat(checkoutGroupCount()).isEqualTo(1);
        assertThat(customerOrderCount()).isZero();
    }

    @Test
    @DisplayName("Fulfillment failure creates no partial restaurant orders")
    void failedRestaurantOrderRollsBackCheckout() throws Exception {
        addItem("D0001", 1);
        addItem("D0004", 1);
        JsonNode checkout = confirmOnlyData(addressId);
        String checkoutId = checkout.get("checkoutId").asString();

        String orderId = "order_test_rollback";
        when(razorpayClient.createOrder(anyLong(), anyString(), anyString()))
                .thenAnswer(invocation -> new RazorpayOrder(
                        orderId,
                        ((Number) invocation.getArgument(0)).longValue(),
                        "INR"));
        MvcResult created = mockMvc.perform(post("/api/v1/payments/create")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("checkoutId", checkoutId))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode payment = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("data");
        String paymentId = "pay_test_rollback";
        when(razorpayClient.fetchPayment(paymentId)).thenReturn(new RazorpayPayment(
                paymentId, orderId, payment.get("amount").asLong(), "INR", "captured"));
        String signature = hmacSha256Hex(
                orderId + "|" + paymentId, razorpayProperties.keySecret());

        doThrow(new DataIntegrityViolationException("forced order-item failure"))
                .when(orderItemRepository).saveAll(anyList());

        mockMvc.perform(post("/api/v1/payments/verify")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "razorpayOrderId", orderId,
                                "razorpayPaymentId", paymentId,
                                "razorpaySignature", signature))))
                .andExpect(status().isConflict());

        assertThat(checkoutGroupCount()).isEqualTo(1);
        assertThat(customerOrderCount()).isZero();
        assertThat(orderItemCount()).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM payment_attempts", String.class)).isEqualTo("PENDING");
        assertThat(cartItemCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("Order history is paginated and checkout-scoped")
    void orderHistoryPagination() throws Exception {
        addItem("D0001", 1);
        String firstCheckout = confirmData(addressId).get("checkoutId").asString();
        Thread.sleep(10);
        addItem("D0004", 1);
        String secondCheckout = confirmData(addressId).get("checkoutId").asString();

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
        JsonNode checkout = confirmData(addressId);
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
    @DisplayName("Customer cancellation follows the transition policy")
    void customerCancellationPolicy() throws Exception {
        addItem("D0001", 1);
        addItem("D0004", 1);
        JsonNode checkout = confirmData(addressId);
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
                .andExpect(jsonPath("$.data.refund.status").value("PENDING"));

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
                        .content(checkoutJson(addressId)))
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

    private MockHttpServletRequestBuilder confirmRequest(UUID address) throws Exception {
        return post(CONFIRM_URL)
                .header(HttpHeaders.AUTHORIZATION, session.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(checkoutJson(address));
    }

    private JsonNode previewData(UUID address) throws Exception {
        return performData(previewRequest(address));
    }

    private JsonNode confirmData(UUID address) throws Exception {
        JsonNode checkout = confirmOnlyData(address);
        return payCheckout(checkout.get("checkoutId").asString());
    }

    private JsonNode confirmOnlyData(UUID address) throws Exception {
        return performData(confirmRequest(address));
    }

    private JsonNode payCheckout(String checkoutId) throws Exception {
        String orderId = "order_test_" + UUID.randomUUID();
        when(razorpayClient.createOrder(anyLong(), anyString(), anyString()))
                .thenAnswer(invocation -> new RazorpayOrder(
                        orderId,
                        ((Number) invocation.getArgument(0)).longValue(),
                        "INR"));

        MvcResult created = mockMvc.perform(post("/api/v1/payments/create")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("checkoutId", checkoutId))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode payment = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("data");
        long amount = payment.get("amount").asLong();
        String razorpayOrderId = payment.get("razorpayOrderId").asString();

        String paymentId = "pay_test_" + UUID.randomUUID();
        when(razorpayClient.fetchPayment(paymentId))
                .thenReturn(new RazorpayPayment(paymentId, razorpayOrderId, amount, "INR", "captured"));
        String signature = hmacSha256Hex(
                razorpayOrderId + "|" + paymentId, razorpayProperties.keySecret());

        MvcResult verified = mockMvc.perform(post("/api/v1/payments/verify")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "razorpayOrderId", razorpayOrderId,
                                "razorpayPaymentId", paymentId,
                                "razorpaySignature", signature))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(verified.getResponse().getContentAsString())
                .get("data").get("checkout");
    }

    private JsonNode performData(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }

    private JsonNode getData(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }

    private MockHttpServletRequestBuilder authedGet(String url) {
        return get(url).header(HttpHeaders.AUTHORIZATION, session.bearer());
    }

    private String checkoutJson(UUID address) {
        return objectMapper.writeValueAsString(Map.of("addressId", address.toString()));
    }

    private UUID createAddress(UUID userId, String line1) {
        AppUser user = appUserRepository.findById(userId).orElseThrow();
        Instant now = Instant.now();
        DeliveryAddress address = new DeliveryAddress(
                UUID.randomUUID(), user, "HOME", line1, null, "Bengaluru",
                "Karnataka", "560001", new BigDecimal("12.971599"),
                new BigDecimal("77.594566"), "+919876543210", false, true, now, now);
        return deliveryAddressRepository.saveAndFlush(address).getId();
    }

    private long checkoutGroupCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM checkout_groups", Long.class);
    }

    private long customerOrderCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM customer_orders", Long.class);
    }

    private long orderItemCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM order_items", Long.class);
    }

    private long cartItemCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cart_items", Long.class);
    }

    private long activeCartCount() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM carts WHERE status = 'ACTIVE'", Long.class);
    }

    private void seedCatalog() {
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
                    false, (short) 2, "333.33", true, Allergen.GLUTEN));
            entityManager.persist(dish("D0008", gamma, "Gamma Salad", VegType.VEG,
                    true, (short) 1, "100.00", true));
            entityManager.persist(dish("D0010", beta, "Beta Sweet", VegType.VEG,
                    true, (short) 1, "333.33", true));
        });
    }

    private Restaurant restaurant(String id, String name, boolean isOpen) {
        return new Restaurant(
                id, name, "Bengaluru", "North Indian", name + " description",
                new BigDecimal("12.971599"), new BigDecimal("77.594566"),
                new BigDecimal("4.5"), "10:00-23:00", LocalTime.of(10, 0),
                LocalTime.of(23, 0), false, isOpen, (short) 2, null, NOW, NOW);
    }

    private static String hmacSha256Hex(String value, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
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
