package com.twiggy.genie.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.delivery.DeliverySimulationJob;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.CheckoutGroup;
import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.OrderItem;
import com.twiggy.genie.entity.OrderStatusHistory;
import com.twiggy.genie.entity.PaymentAttempt;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.OrderActorType;
import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.enums.PaymentStatus;
import com.twiggy.genie.exception.InvalidOrderStateException;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.payment.RazorpayClient;
import com.twiggy.genie.payment.RazorpayClient.RazorpayRefund;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.restaurant.service.RestaurantOrderService;
import com.twiggy.genie.support.IntegrationTestSupport;
import com.twiggy.genie.support.IntegrationTestSupport.Session;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class RestaurantOperationsIntegrationTest {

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
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private RestaurantOrderService restaurantOrderService;
    @Autowired private DeliverySimulationJob deliverySimulationJob;

    @MockitoBean private RazorpayClient razorpayClient;

    private Session operator;
    private Session customer;
    private UUID pairedFirstOrder;
    private UUID pairedSecondOrder;
    private UUID rejectableOrder;
    private UUID concurrentOrder;
    private UUID simulatedOrder;
    private UUID cancelledOrder;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.execute(IntegrationTestSupport.TRUNCATE_ALL_SQL);
        seedRestaurantsAndDishes();
        operator = IntegrationTestSupport.registerAndLogin(
                mockMvc, objectMapper, "operator@example.com");
        customer = IntegrationTestSupport.registerAndLogin(
                mockMvc, objectMapper, "customer-orders@example.com");
        jdbcTemplate.update("""
                INSERT INTO restaurant_operators (user_id, restaurant_id)
                VALUES (?, 'R001')
                """, operator.userId());

        AppUser customerUser = appUserRepository.findById(customer.userId()).orElseThrow();
        UUID pairGroup = uuid(801);
        createGroup(pairGroup, customerUser,
                new BigDecimal("220.00"), new BigDecimal("80.00"),
                new BigDecimal("11.00"), new BigDecimal("311.00"));
        pairedFirstOrder = uuid(811);
        pairedSecondOrder = uuid(812);
        createOrder(pairedFirstOrder, pairGroup, customerUser, "R001", "D0001", NOW);
        createOrder(pairedSecondOrder, pairGroup, customerUser, "R002", "D0003", NOW);

        rejectableOrder = createSingleOrder(uuid(821), uuid(820), customerUser, "R001", "D0001");
        concurrentOrder = createSingleOrder(uuid(831), uuid(830), customerUser, "R001", "D0001");
        simulatedOrder = createSingleOrder(uuid(841), uuid(840), customerUser, "R001", "D0001");
        cancelledOrder = createSingleOrder(uuid(851), uuid(850), customerUser, "R001", "D0001");
        jdbcTemplate.update("UPDATE customer_orders SET status = 'CANCELLED' WHERE id = ?",
                cancelledOrder);
    }

    @Test
    @DisplayName("Restaurant order listing is scoped to the assigned restaurant")
    void restaurantOrderListingIsScoped() throws Exception {
        mockMvc.perform(get("/api/v1/restaurants/R001/orders")
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(5));

        mockMvc.perform(get("/api/v1/restaurants/R002/orders")
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/restaurants/R001/orders")
                        .header(HttpHeaders.AUTHORIZATION, customer.bearer()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/restaurants/R001/orders"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/restaurants/R001/orders")
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer())
                        .param("status", "CANCELLED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].orderId").value(cancelledOrder.toString()));

        mockMvc.perform(get("/api/v1/restaurants/R001/orders/" + pairedSecondOrder)
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Restaurant can accept and reject only eligible incoming orders")
    void acceptAndRejectOrders() throws Exception {
        mockMvc.perform(post("/api/v1/restaurants/R001/orders/" + pairedFirstOrder + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.statusHistory.length()").value(2))
                .andExpect(jsonPath("$.data.statusHistory[1].actorType").value("RESTAURANT"));

        mockMvc.perform(post("/api/v1/restaurants/R001/orders/" + rejectableOrder + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Out of stock\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.statusHistory[1].note").value("Out of stock"))
                .andExpect(jsonPath("$.data.statusHistory[1].actorType").value("RESTAURANT"));

        mockMvc.perform(post("/api/v1/restaurants/R001/orders/" + pairedFirstOrder + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer()))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/restaurants/R001/orders/" + pairedFirstOrder + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Rejecting a paid order creates one pending refund")
    void rejectionCreatesRefund() throws Exception {
        AppUser customerUser = appUserRepository.findById(customer.userId()).orElseThrow();
        createPaidAttempt(uuid(820), customerUser, 14500L);
        doAnswer(invocation -> new RazorpayRefund(
                "rfnd_test_rejection",
                invocation.getArgument(0),
                ((Number) invocation.getArgument(1)).longValue(),
                "INR",
                "pending"))
                .when(razorpayClient)
                .createRefund(anyString(), anyLong(), anyString(), anyString());

        mockMvc.perform(post("/api/v1/restaurants/R001/orders/" + rejectableOrder + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Kitchen closed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refunds", Long.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT amount FROM refunds", Long.class))
                .isEqualTo(14500L);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM refunds", String.class))
                .isEqualTo("PENDING");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT changed_by_type FROM order_status_history
                WHERE order_id = ? ORDER BY history_sequence DESC LIMIT 1
                """, String.class, rejectableOrder)).isEqualTo("RESTAURANT");
    }

    @Test
    @DisplayName("Restaurant status transitions follow the lifecycle and are audited")
    void restaurantStatusTransitions() throws Exception {
        accept(pairedFirstOrder);

        updateStatus(pairedFirstOrder, "PREPARING")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PREPARING"));
        updateStatus(pairedFirstOrder, "OUT_FOR_DELIVERY")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("OUT_FOR_DELIVERY"));
        updateStatus(pairedFirstOrder, "DELIVERED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DELIVERED"))
                .andExpect(jsonPath("$.data.statusHistory.length()").value(5));

        updateStatus(pairedFirstOrder, "PREPARING")
                .andExpect(status().isConflict());
        updateStatus(pairedFirstOrder, "CANCELLED")
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Multi-restaurant orders keep independent statuses and tracking history")
    void multiRestaurantIndependentStatuses() throws Exception {
        accept(pairedFirstOrder);

        mockMvc.perform(get("/api/v1/orders/" + pairedFirstOrder + "/tracking")
                        .header(HttpHeaders.AUTHORIZATION, customer.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.statusHistory[0].toStatus").value("PLACED"))
                .andExpect(jsonPath("$.data.statusHistory[1].toStatus").value("ACCEPTED"));

        mockMvc.perform(get("/api/v1/orders/" + pairedSecondOrder + "/tracking")
                        .header(HttpHeaders.AUTHORIZATION, customer.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PLACED"))
                .andExpect(jsonPath("$.data.statusHistory.length()").value(1));

        mockMvc.perform(get("/api/v1/orders/" + pairedFirstOrder + "/tracking")
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Delivery simulator advances eligible orders one step per tick")
    void deliverySimulatorProgressesSafely() throws Exception {
        accept(simulatedOrder);
        setOldUpdatedAt(simulatedOrder);

        assertThat(deliverySimulationJob.simulate(Instant.now())).isEqualTo(1);
        assertThat(orderStatus(simulatedOrder)).isEqualTo("PREPARING");
        // Updated timestamp prevents a second step in the same time window.
        assertThat(deliverySimulationJob.simulate(Instant.now())).isZero();

        setOldUpdatedAt(simulatedOrder);
        deliverySimulationJob.simulate(Instant.now());
        assertThat(orderStatus(simulatedOrder)).isEqualTo("OUT_FOR_DELIVERY");

        setOldUpdatedAt(simulatedOrder);
        deliverySimulationJob.simulate(Instant.now());
        assertThat(orderStatus(simulatedOrder)).isEqualTo("DELIVERED");

        setOldUpdatedAt(simulatedOrder);
        deliverySimulationJob.simulate(Instant.now());
        assertThat(orderStatus(simulatedOrder)).isEqualTo("DELIVERED");
    }

    @Test
    @DisplayName("Delivery simulator skips rejected and cancelled orders")
    void deliverySimulatorSkipsTerminalOrders() throws Exception {
        mockMvc.perform(post("/api/v1/restaurants/R001/orders/" + rejectableOrder + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
        setOldUpdatedAt(rejectableOrder);
        setOldUpdatedAt(cancelledOrder);

        assertThat(deliverySimulationJob.simulate(Instant.now())).isZero();

        assertThat(orderStatus(rejectableOrder)).isEqualTo("REJECTED");
        assertThat(orderStatus(cancelledOrder)).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("Concurrent acceptance updates the order once")
    void concurrentAcceptance() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Void> accept = () -> {
            start.await();
            restaurantOrderService.accept(operator.userId(), "R001", concurrentOrder);
            return null;
        };
        int successes = 0;
        int failures = 0;
        try {
            Future<Void> first = executor.submit(accept);
            Future<Void> second = executor.submit(accept);
            start.countDown();
            for (Future<Void> future : List.of(first, second)) {
                try {
                    future.get(30, TimeUnit.SECONDS);
                    successes++;
                } catch (ExecutionException ex) {
                    assertThat(ex.getCause()).isInstanceOf(InvalidOrderStateException.class);
                    failures++;
                }
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(successes).isEqualTo(1);
        assertThat(failures).isEqualTo(1);
        assertThat(orderStatus(concurrentOrder)).isEqualTo("ACCEPTED");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM order_status_history WHERE order_id = ?
                """, Long.class, concurrentOrder)).isEqualTo(2);
    }

    private void accept(UUID orderId) throws Exception {
        mockMvc.perform(post("/api/v1/restaurants/R001/orders/" + orderId + "/accept")
                        .header(HttpHeaders.AUTHORIZATION, operator.bearer()))
                .andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.ResultActions updateStatus(UUID orderId, String status)
            throws Exception {
        return mockMvc.perform(patch("/api/v1/restaurants/R001/orders/" + orderId + "/status")
                .header(HttpHeaders.AUTHORIZATION, operator.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("status", status))));
    }

    private String orderStatus(UUID orderId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM customer_orders WHERE id = ?", String.class, orderId);
    }

    private void setOldUpdatedAt(UUID orderId) {
        jdbcTemplate.update("""
                UPDATE customer_orders SET updated_at = NOW() - INTERVAL '10 minutes'
                WHERE id = ?
                """, orderId);
    }

    private void createPaidAttempt(UUID groupId, AppUser user, long amount) {
        transactionTemplate.executeWithoutResult(status -> {
            CheckoutGroup group = entityManager.find(CheckoutGroup.class, groupId);
            PaymentAttempt attempt = new PaymentAttempt(
                    UUID.randomUUID(), group, user, amount, "INR", PaymentStatus.PAID,
                    NOW, NOW);
            attempt.attachRazorpayOrderId("order_test_" + UUID.randomUUID(), NOW);
            attempt.markPaid("pay_test_" + UUID.randomUUID(), NOW);
            entityManager.persist(attempt);
        });
    }

    private UUID createSingleOrder(UUID orderId, UUID groupId, AppUser user,
                                   String restaurantId, String dishId) {
        createGroup(groupId, user,
                new BigDecimal("100.00"), new BigDecimal("40.00"),
                new BigDecimal("5.00"), new BigDecimal("145.00"));
        createOrder(orderId, groupId, user, restaurantId, dishId, NOW);
        return orderId;
    }

    private void createGroup(UUID id, AppUser user, BigDecimal itemTotal,
                             BigDecimal deliveryFee, BigDecimal taxes, BigDecimal grandTotal) {
        transactionTemplate.executeWithoutResult(status -> {
            CheckoutGroup group = new CheckoutGroup(
                    id, user, null, 0, itemTotal, deliveryFee, taxes, grandTotal,
                    "INR", NOW, NOW);
            entityManager.persist(group);
        });
    }

    private void createOrder(UUID id, UUID groupId, AppUser user, String restaurantId,
                             String dishId, Instant createdAt) {
        transactionTemplate.executeWithoutResult(status -> {
            CheckoutGroup group = entityManager.find(CheckoutGroup.class, groupId);
            Restaurant restaurant = entityManager.find(Restaurant.class, restaurantId);
            Dish dish = entityManager.find(Dish.class, dishId);
            BigDecimal deliveryFee = new BigDecimal("40.00");
            BigDecimal taxes = dish.getPrice()
                    .multiply(new BigDecimal("0.05"))
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal grandTotal = dish.getPrice().add(deliveryFee).add(taxes);
            CustomerOrder order = new CustomerOrder(
                    id, user, restaurant, restaurant.getName(), restaurant.getCity(),
                    restaurant.getCuisine(), restaurant.getLat(), restaurant.getLng(),
                    null, "HOME", "1 Main Road", null, "Bengaluru", "Karnataka",
                    "560001", new BigDecimal("12.971599"), new BigDecimal("77.594566"),
                    "+919876543210", OrderStatus.PLACED, PaymentStatus.PAID,
                    dish.getPrice(), deliveryFee, taxes,
                    BigDecimal.ZERO, grandTotal, "INR", null,
                    UUID.randomUUID(), createdAt.plusSeconds(900), null, 0,
                    createdAt, null, null, createdAt, createdAt, group);
            entityManager.persist(order);
            entityManager.persist(new OrderItem(
                    UUID.randomUUID(), order, dish, dish.getName(), dish.getVegType(),
                    dish.isJainFriendly(), dish.getSpiceLevel(), dish.getPrice(), 1,
                    dish.getPrice()));
            entityManager.persist(new OrderStatusHistory(
                    UUID.randomUUID(), order, null, OrderStatus.PLACED,
                    OrderActorType.CUSTOMER, user, "Order placed", createdAt));
        });
    }

    private void seedRestaurantsAndDishes() {
        transactionTemplate.executeWithoutResult(status -> {
            Restaurant alpha = new Restaurant(
                    "R001", "Alpha Kitchen", "Bengaluru", "North Indian", "Alpha",
                    new BigDecimal("12.971599"), new BigDecimal("77.594566"),
                    new BigDecimal("4.5"), "10:00-23:00", LocalTime.of(10, 0),
                    LocalTime.of(23, 0), false, true, (short) 2, null, NOW, NOW);
            Restaurant beta = new Restaurant(
                    "R002", "Beta Kitchen", "Mumbai", "Seafood", "Beta",
                    new BigDecimal("19.076000"), new BigDecimal("72.877700"),
                    new BigDecimal("4.2"), "10:00-23:00", LocalTime.of(10, 0),
                    LocalTime.of(23, 0), false, true, (short) 3, null, NOW, NOW);
            entityManager.persist(alpha);
            entityManager.persist(beta);
            entityManager.persist(new Dish(
                    "D0001", alpha, "Paneer Tikka", VegType.VEG, true, (short) 2,
                    new BigDecimal("100.00"), (short) 15, new BigDecimal("4.5"),
                    true, null, NOW, NOW));
            entityManager.persist(new Dish(
                    "D0003", beta, "Fish Fry", VegType.NONVEG, false, (short) 4,
                    new BigDecimal("120.00"), (short) 20, new BigDecimal("4.1"),
                    true, null, NOW, NOW));
        });
    }

    private static UUID uuid(int suffix) {
        return UUID.fromString(String.format("40000000-0000-0000-0000-%012d", suffix));
    }
}
