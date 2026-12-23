package com.twiggy.genie.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.cart.dto.request.AddCartItemRequest;
import com.twiggy.genie.cart.service.CartService;
import com.twiggy.genie.config.RazorpayProperties;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.DeliveryAddress;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.payment.RazorpayClient.RazorpayOrder;
import com.twiggy.genie.payment.RazorpayClient.RazorpayPayment;
import com.twiggy.genie.payment.dto.request.VerifyPaymentRequest;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.DeliveryAddressRepository;
import com.twiggy.genie.support.IntegrationTestSupport;
import com.twiggy.genie.support.IntegrationTestSupport.Session;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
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
class PaymentIntegrationTest {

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

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private EntityManager entityManager;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private CartService cartService;
    @Autowired private PaymentService paymentService;
    @Autowired private RazorpayProperties razorpayProperties;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private DeliveryAddressRepository deliveryAddressRepository;

    @MockitoBean private RazorpayClient razorpayClient;

    private Session session;
    private UUID addressId;
    private Session otherSession;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.execute(IntegrationTestSupport.TRUNCATE_ALL_SQL);
        seedCatalog();
        session = IntegrationTestSupport.registerAndLogin(
                mockMvc, objectMapper, "payment@example.com");
        addressId = createAddress(session.userId(), "1 Main Road");
        otherSession = IntegrationTestSupport.registerAndLogin(
                mockMvc, objectMapper, "other-payment@example.com");
    }

    @Test
    @DisplayName("Creates a sandbox payment order for the checkout amount in paise")
    void createsPaymentOrder() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup setup = createPayment(session, checkoutId);

        assertThat(setup.amount()).isEqualTo(30250L);
        assertThat(setup.currency()).isEqualTo("INR");
        assertThat(setup.keyId()).isEqualTo("rzp_test_testonly");
        assertThat(setup.orderId()).startsWith("order_test_");
        assertThat(paymentStatus(setup.orderId())).isEqualTo("PENDING");
        assertThat(customerOrderCount()).isZero();

        mockMvc.perform(get("/api/v1/payments/" + setup.paymentId())
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkoutId").value(checkoutId.toString()))
                .andExpect(jsonPath("$.data.razorpayOrderId").value(setup.orderId()))
                .andExpect(jsonPath("$.data.amount").value(30250))
                .andExpect(jsonPath("$.data.currency").value("INR"))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.keySecret").doesNotExist());
    }

    @Test
    @DisplayName("Rejects foreign and nonexistent checkouts for payment creation")
    void rejectsForeignAndInvalidCheckout() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");

        mockMvc.perform(createPaymentRequest(otherSession, checkoutId))
                .andExpect(status().isNotFound());
        mockMvc.perform(createPaymentRequest(session, UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Prevents multiple active payment attempts for one checkout")
    void duplicatePaymentCreationRejected() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        createPayment(session, checkoutId);

        mockMvc.perform(createPaymentRequest(session, checkoutId))
                .andExpect(status().isConflict());
        assertThat(paymentAttemptCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Rejects an invalid payment signature without changing state")
    void rejectsInvalidSignature() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup setup = createPayment(session, checkoutId);

        mockMvc.perform(verifyRequest(session, setup.orderId(), "pay_test_invalid", "0".repeat(64)))
                .andExpect(status().isBadRequest());

        assertThat(paymentStatus(setup.orderId())).isEqualTo("PENDING");
        assertThat(customerOrderCount()).isZero();
    }

    @Test
    @DisplayName("Rejects an unknown Razorpay order ID")
    void rejectsUnknownOrder() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        createPayment(session, checkoutId);

        mockMvc.perform(verifyRequest(
                        session, "order_unknown", "pay_test_unknown", "signature"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Rejects wrong amount and wrong currency from Razorpay")
    void rejectsWrongAmountOrCurrency() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup setup = createPayment(session, checkoutId);
        String paymentId = "pay_test_amount";

        when(razorpayClient.fetchPayment(paymentId)).thenReturn(new RazorpayPayment(
                paymentId, setup.orderId(), setup.amount() + 1, "INR", "captured"));
        mockMvc.perform(verifyRequest(session, setup.orderId(), paymentId,
                        signature(setup.orderId(), paymentId)))
                .andExpect(status().isBadRequest());

        when(razorpayClient.fetchPayment(paymentId)).thenReturn(new RazorpayPayment(
                paymentId, setup.orderId(), setup.amount(), "USD", "captured"));
        mockMvc.perform(verifyRequest(session, setup.orderId(), paymentId,
                        signature(setup.orderId(), paymentId)))
                .andExpect(status().isBadRequest());

        assertThat(paymentStatus(setup.orderId())).isEqualTo("PENDING");
        assertThat(customerOrderCount()).isZero();
    }

    @Test
    @DisplayName("A failed payment creates no orders and can be retried")
    void failedPaymentCanBeRetried() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup first = createPayment(session, checkoutId);
        String failedPaymentId = "pay_test_failed";
        when(razorpayClient.fetchPayment(failedPaymentId)).thenReturn(new RazorpayPayment(
                failedPaymentId, first.orderId(), first.amount(), "INR", "failed"));

        mockMvc.perform(verifyRequest(session, first.orderId(), failedPaymentId,
                        signature(first.orderId(), failedPaymentId)))
                .andExpect(status().isBadRequest());
        assertThat(paymentStatus(first.orderId())).isEqualTo("FAILED");
        assertThat(customerOrderCount()).isZero();

        PaymentSetup retry = createPayment(session, checkoutId);
        verifySuccess(retry);
        assertThat(customerOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Successful verification is idempotent and creates one order set")
    void successfulVerificationIsIdempotent() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup setup = createPayment(session, checkoutId);
        String paymentId = "pay_test_success";
        when(razorpayClient.fetchPayment(paymentId)).thenReturn(new RazorpayPayment(
                paymentId, setup.orderId(), setup.amount(), "INR", "captured"));
        String signature = signature(setup.orderId(), paymentId);

        mockMvc.perform(verifyRequest(session, setup.orderId(), paymentId, signature))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.checkout.orders.length()").value(1));
        mockMvc.perform(verifyRequest(session, setup.orderId(), paymentId, signature))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkout.orders.length()").value(1));

        assertThat(paymentStatus(setup.orderId())).isEqualTo("PAID");
        assertThat(customerOrderCount()).isEqualTo(1);
        assertThat(orderItemCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Concurrent verification creates only one order set")
    void concurrentVerificationCreatesOneOrderSet() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup setup = createPayment(session, checkoutId);
        String paymentId = "pay_test_concurrent";
        when(razorpayClient.fetchPayment(paymentId)).thenReturn(new RazorpayPayment(
                paymentId, setup.orderId(), setup.amount(), "INR", "captured"));
        String signature = signature(setup.orderId(), paymentId);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Void> verify = () -> {
            start.await();
            paymentService.verifyPayment(session.userId(),
                    new VerifyPaymentRequest(setup.orderId(), paymentId, signature));
            return null;
        };
        try {
            Future<Void> first = executor.submit(verify);
            Future<Void> second = executor.submit(verify);
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(customerOrderCount()).isEqualTo(1);
        assertThat(orderItemCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Captured webhook is idempotent and a delayed failure cannot overwrite it")
    void capturedWebhookIsIdempotent() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup setup = createPayment(session, checkoutId);
        String paymentId = "pay_test_webhook";

        sendWebhook("evt_captured_1", "payment.captured",
                setup.orderId(), paymentId, setup.amount(), "INR", null)
                .andExpect(status().isOk());
        sendWebhook("evt_captured_1", "payment.captured",
                setup.orderId(), paymentId, setup.amount(), "INR", null)
                .andExpect(status().isOk());
        sendWebhook("evt_captured_2", "payment.captured",
                setup.orderId(), paymentId, setup.amount(), "INR", null)
                .andExpect(status().isOk());
        sendWebhook("evt_failed_1", "payment.failed",
                setup.orderId(), paymentId, setup.amount(), "INR", null)
                .andExpect(status().isOk());

        assertThat(paymentStatus(setup.orderId())).isEqualTo("PAID");
        assertThat(customerOrderCount()).isEqualTo(1);
        assertThat(webhookEventCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("Captured webhook recovers after an earlier failure event")
    void capturedWebhookRecoversAfterFailure() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup setup = createPayment(session, checkoutId);
        String paymentId = "pay_test_webhook_recovery";

        sendWebhook("evt_failed_2", "payment.failed",
                setup.orderId(), paymentId, setup.amount(), "INR", null)
                .andExpect(status().isOk());
        assertThat(paymentStatus(setup.orderId())).isEqualTo("FAILED");
        assertThat(customerOrderCount()).isZero();

        sendWebhook("evt_captured_2", "payment.captured",
                setup.orderId(), paymentId, setup.amount(), "INR", null)
                .andExpect(status().isOk());
        assertThat(paymentStatus(setup.orderId())).isEqualTo("PAID");
        assertThat(customerOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Invalid webhook signature is rejected before persistence")
    void invalidWebhookSignatureRejected() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup setup = createPayment(session, checkoutId);

        sendWebhook("evt_invalid", "payment.captured",
                setup.orderId(), "pay_test_invalid_webhook", setup.amount(), "INR", "bad")
                .andExpect(status().isBadRequest());

        assertThat(webhookEventCount()).isZero();
        assertThat(paymentStatus(setup.orderId())).isEqualTo("PENDING");
        assertThat(customerOrderCount()).isZero();
    }

    @Test
    @DisplayName("A stale pending attempt expires and allows a new payment")
    void stalePendingAttemptExpires() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup first = createPayment(session, checkoutId);
        jdbcTemplate.update("""
                UPDATE payment_attempts SET created_at = NOW() - INTERVAL '16 minutes'
                WHERE id = ?
                """, first.paymentId());

        PaymentSetup second = createPayment(session, checkoutId);

        assertThat(second.paymentId()).isNotEqualTo(first.paymentId());
        assertThat(paymentAttemptCount()).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM payment_attempts WHERE id = ?",
                String.class, first.paymentId())).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("Webhook without a signature is rejected")
    void webhookWithoutSignatureRejected() throws Exception {
        mockMvc.perform(post("/api/v1/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Webhook amount mismatch does not mark the payment paid")
    void webhookAmountMismatchIgnored() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup setup = createPayment(session, checkoutId);

        sendWebhook("evt_amount_mismatch", "payment.captured",
                setup.orderId(), "pay_test_mismatch", setup.amount() + 1, "INR", null)
                .andExpect(status().isOk());

        assertThat(paymentStatus(setup.orderId())).isEqualTo("PENDING");
        assertThat(customerOrderCount()).isZero();
    }

    @Test
    @DisplayName("Razorpay API failure marks the attempt failed and allows retry")
    void razorpayFailureAllowsRetry() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        when(razorpayClient.createOrder(anyLong(), anyString(), anyString()))
                .thenThrow(new com.twiggy.genie.exception.RazorpayGatewayException("timeout"));

        mockMvc.perform(createPaymentRequest(session, checkoutId))
                .andExpect(status().isBadGateway());
        assertThat(paymentAttemptCount()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM payment_attempts", String.class)).isEqualTo("FAILED");

        PaymentSetup retry = createPayment(session, checkoutId);
        verifySuccess(retry);
        assertThat(customerOrderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Successful payment creates one order per restaurant")
    void successfulPaymentCreatesSeparateRestaurantOrders() throws Exception {
        UUID checkoutId = confirmCheckout("D0001", "D0004");
        PaymentSetup setup = createPayment(session, checkoutId);
        assertThat(setup.amount()).isEqualTo(81500L);

        JsonNode verification = verifySuccess(setup);
        assertThat(verification.get("checkout").get("orders").size()).isEqualTo(2);
        assertThat(customerOrderCount()).isEqualTo(2);
        assertThat(orderItemCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("Customers cannot access another customer's payment")
    void crossCustomerPaymentAccess() throws Exception {
        UUID checkoutId = confirmCheckout("D0001");
        PaymentSetup setup = createPayment(session, checkoutId);

        mockMvc.perform(get("/api/v1/payments/" + setup.paymentId())
                        .header(HttpHeaders.AUTHORIZATION, otherSession.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(verifyRequest(
                        otherSession, setup.orderId(), "pay_test_other", "signature"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Payment endpoints require authentication")
    void unauthenticatedRequests() throws Exception {
        mockMvc.perform(post("/api/v1/payments/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"checkoutId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/payments/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/payments/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    private UUID confirmCheckout(String... dishIds) throws Exception {
        for (String dishId : dishIds) {
            cartService.addItem(session.userId(), new AddCartItemRequest(dishId, 1));
        }
        MvcResult result = mockMvc.perform(post("/api/v1/checkout/confirm")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("addressId", addressId.toString()))))
                .andExpect(status().isOk())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("checkoutId").asString());
    }

    private PaymentSetup createPayment(Session owner, UUID checkoutId) throws Exception {
        String orderId = "order_test_" + UUID.randomUUID();
        doAnswer(invocation -> new RazorpayOrder(
                orderId,
                ((Number) invocation.getArgument(0)).longValue(),
                "INR")).when(razorpayClient)
                .createOrder(anyLong(), anyString(), anyString());

        MvcResult result = mockMvc.perform(createPaymentRequest(owner, checkoutId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
        return new PaymentSetup(
                UUID.fromString(data.get("paymentId").asString()),
                checkoutId,
                data.get("razorpayOrderId").asString(),
                data.get("amount").asLong(),
                data.get("currency").asString(),
                data.get("keyId").asString());
    }

    private JsonNode verifySuccess(PaymentSetup setup) throws Exception {
        String paymentId = "pay_test_" + UUID.randomUUID();
        when(razorpayClient.fetchPayment(paymentId)).thenReturn(new RazorpayPayment(
                paymentId, setup.orderId(), setup.amount(), setup.currency(), "captured"));
        MvcResult result = mockMvc.perform(verifyRequest(
                        session, setup.orderId(), paymentId, signature(setup.orderId(), paymentId)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }

    private MockHttpServletRequestBuilder createPaymentRequest(Session owner, UUID checkoutId)
            throws Exception {
        return post("/api/v1/payments/create")
                .header(HttpHeaders.AUTHORIZATION, owner.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("checkoutId", checkoutId)));
    }

    private MockHttpServletRequestBuilder verifyRequest(Session owner, String orderId,
                                                        String paymentId, String signature)
            throws Exception {
        return post("/api/v1/payments/verify")
                .header(HttpHeaders.AUTHORIZATION, owner.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "razorpayOrderId", orderId,
                        "razorpayPaymentId", paymentId,
                        "razorpaySignature", signature)));
    }

    private org.springframework.test.web.servlet.ResultActions sendWebhook(
            String eventId, String eventType, String orderId, String paymentId,
            long amount, String currency, String signatureOverride) throws Exception {
        Map<String, Object> entity = new LinkedHashMap<>();
        entity.put("id", paymentId);
        entity.put("order_id", orderId);
        entity.put("amount", amount);
        entity.put("currency", currency);
        entity.put("status", "payment.captured".equals(eventType) ? "captured" : "failed");
        Map<String, Object> payload = Map.of(
                "event", eventType,
                "payload", Map.of("payment", Map.of("entity", entity)));
        String body = objectMapper.writeValueAsString(payload);
        String signature = signatureOverride == null
                ? hmacSha256Hex(body, razorpayProperties.webhookSecret())
                : signatureOverride;
        return mockMvc.perform(post("/api/v1/payments/webhook")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Razorpay-Signature", signature)
                .header("X-Razorpay-Event-Id", eventId)
                .content(body));
    }

    private String signature(String orderId, String paymentId) throws Exception {
        return hmacSha256Hex(orderId + "|" + paymentId, razorpayProperties.keySecret());
    }

    private String hmacSha256Hex(String value, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return java.util.HexFormat.of().formatHex(
                mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    }

    private String paymentStatus(String orderId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM payment_attempts WHERE razorpay_order_id = ?",
                String.class, orderId);
    }

    private long paymentAttemptCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM payment_attempts", Long.class);
    }

    private long customerOrderCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM customer_orders", Long.class);
    }

    private long orderItemCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM order_items", Long.class);
    }

    private long webhookEventCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM payment_webhook_events", Long.class);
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

    private void seedCatalog() {
        transactionTemplate.executeWithoutResult(status -> {
            Restaurant alpha = restaurant("R001", "Alpha Kitchen");
            Restaurant beta = restaurant("R002", "Beta Kitchen");
            entityManager.persist(alpha);
            entityManager.persist(beta);
            entityManager.persist(dish("D0001", alpha, "Paneer Tikka", "250.00"));
            entityManager.persist(dish("D0004", beta, "Fish Fry", "450.00"));
        });
    }

    private Restaurant restaurant(String id, String name) {
        return new Restaurant(
                id, name, "Bengaluru", "North Indian", name + " description",
                new BigDecimal("12.971599"), new BigDecimal("77.594566"),
                new BigDecimal("4.5"), "10:00-23:00", LocalTime.of(10, 0),
                LocalTime.of(23, 0), false, true, (short) 2, null, NOW, NOW);
    }

    private Dish dish(String id, Restaurant restaurant, String name, String price) {
        return new Dish(
                id, restaurant, name, VegType.VEG, true, (short) 2,
                new BigDecimal(price), (short) 15, new BigDecimal("4.2"),
                true, null, NOW, NOW);
    }

    private record PaymentSetup(
            UUID paymentId,
            UUID checkoutId,
            String orderId,
            long amount,
            String currency,
            String keyId) {
    }
}
