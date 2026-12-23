package com.twiggy.genie.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.CartStatus;
import com.twiggy.genie.enums.DatasetImportMode;
import com.twiggy.genie.enums.DatasetImportRunStatus;
import com.twiggy.genie.enums.DatasetSourceFormat;
import com.twiggy.genie.enums.DietType;
import com.twiggy.genie.enums.OrderActorType;
import com.twiggy.genie.enums.OrderStatus;
import com.twiggy.genie.enums.PaymentStatus;
import com.twiggy.genie.enums.UserRole;
import com.twiggy.genie.enums.VegType;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class EntityMappingIntegrationTest {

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

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("context loads and Hibernate validates schema mappings")
    void contextLoadsWithSchemaValidation() {
        assertThat(entityManager).isNotNull();
    }

    @Test
    @DisplayName("persists and reloads AppUser with roles and allergens")
    void persistsAppUserWithElementCollections() {
        UUID userId = UUID.fromString("10000000-0000-0000-0000-000000000001");
        Instant now = Instant.parse("2026-01-01T10:00:00Z");

        transactionTemplate.executeWithoutResult(status -> {
            AppUser user = new AppUser(userId, "entity-user@example.com", "hashed-password", "Entity User",
                    "9999999999", AccountStatus.ACTIVE, false, now, now);
            user.addRole(UserRole.ROLE_CUSTOMER);
            user.addRole(UserRole.ROLE_ADMIN);
            user.addAllergen(Allergen.PEANUT);
            user.addAllergen(Allergen.DAIRY);
            entityManager.persist(user);
            entityManager.flush();
            entityManager.clear();

            AppUser reloaded = entityManager.find(AppUser.class, userId);
            assertThat(reloaded).isNotNull();
            assertThat(reloaded.getEmail()).isEqualTo("entity-user@example.com");
            assertThat(reloaded.getStatus()).isEqualTo(AccountStatus.ACTIVE);
            assertThat(reloaded.getRoles()).containsExactlyInAnyOrder(UserRole.ROLE_CUSTOMER, UserRole.ROLE_ADMIN);
            assertThat(reloaded.getAllergens()).containsExactlyInAnyOrder(Allergen.PEANUT, Allergen.DAIRY);
        });

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM app_users WHERE id = ?", String.class, userId))
                .isEqualTo("ACTIVE");
        assertThat(jdbcTemplate.queryForList("SELECT allergen FROM user_allergens WHERE user_id = ? ORDER BY allergen", String.class, userId))
                .containsExactly("dairy", "peanut");
        assertThat(jdbcTemplate.queryForList("SELECT role FROM user_roles WHERE user_id = ? ORDER BY role", String.class, userId))
                .containsExactly("ROLE_ADMIN", "ROLE_CUSTOMER");
    }

    @Test
    @DisplayName("persists UserProfile with shared primary key and DeliveryAddress")
    void persistsProfileAndAddress() {
        UUID userId = UUID.fromString("10000000-0000-0000-0000-000000000002");
        UUID addressId = UUID.fromString("10000000-0000-0000-0000-000000000012");
        Instant now = Instant.parse("2026-01-01T10:00:00Z");

        transactionTemplate.executeWithoutResult(status -> {
            AppUser user = persistUser(userId, "profile-user@example.com", "Profile User", "9999999992", now);
            UserProfile profile = new UserProfile(user, DietType.VEG, "Bengaluru", new BigDecimal("500.00"),
                    new BigDecimal("2000.00"), now, now);
            entityManager.persist(profile);

            DeliveryAddress address = new DeliveryAddress(addressId, user, "Home", "Line 1", "Line 2", "Bengaluru",
                    "Karnataka", "560001", new BigDecimal("12.971599"), new BigDecimal("77.594566"), "9999999992",
                    true, true, now, now);
            entityManager.persist(address);
            entityManager.flush();
            entityManager.clear();

            UserProfile reloadedProfile = entityManager.find(UserProfile.class, userId);
            DeliveryAddress reloadedAddress = entityManager.find(DeliveryAddress.class, addressId);
            assertThat(reloadedProfile).isNotNull();
            assertThat(reloadedProfile.getUser().getId()).isEqualTo(userId);
            assertThat(reloadedProfile.getDietType()).isEqualTo(DietType.VEG);
            assertThat(reloadedProfile.getBudgetLimit()).isEqualByComparingTo("500.00");
            assertThat(reloadedAddress).isNotNull();
            assertThat(reloadedAddress.getUser().getId()).isEqualTo(userId);
            assertThat(reloadedAddress.getLat()).isEqualByComparingTo("12.971599");
            assertThat(reloadedAddress.isDefault()).isTrue();
        });
    }

    @Test
    @DisplayName("persists refresh token family and refresh token with self references")
    void persistsRefreshTokenEntities() {
        UUID userId = UUID.fromString("10000000-0000-0000-0000-000000000003");
        UUID familyId = UUID.fromString("10000000-0000-0000-0000-000000000013");
        UUID parentTokenId = UUID.fromString("10000000-0000-0000-0000-000000000023");
        UUID childTokenId = UUID.fromString("10000000-0000-0000-0000-000000000033");
        Instant now = Instant.parse("2026-01-01T10:00:00Z");

        transactionTemplate.executeWithoutResult(status -> {
            AppUser user = persistUser(userId, "token-user@example.com", "Token User", "9999999993", now);
            RefreshTokenFamily family = new RefreshTokenFamily(familyId, user, now, null, null);
            entityManager.persist(family);

            RefreshToken parent = new RefreshToken(parentTokenId, family, user, "hash-parent", "jti-parent", null, null,
                    now, now.plusSeconds(3600), null, null, null, "agent", "127.0.0.1");
            entityManager.persist(parent);

            RefreshToken child = new RefreshToken(childTokenId, family, user, "hash-child", "jti-child", parent, null,
                    now.plusSeconds(60), now.plusSeconds(7200), null, null, null, "agent", "127.0.0.1");
            entityManager.persist(child);
            parent.markReplacedBy(child);
            entityManager.flush();
            entityManager.clear();

            RefreshToken reloadedParent = entityManager.find(RefreshToken.class, parentTokenId);
            RefreshToken reloadedChild = entityManager.find(RefreshToken.class, childTokenId);
            assertThat(reloadedParent).isNotNull();
            assertThat(reloadedParent.getReplacedByToken().getId()).isEqualTo(childTokenId);
            assertThat(reloadedChild.getParentToken().getId()).isEqualTo(parentTokenId);
            assertThat(reloadedChild.matchesTokenHash("hash-child")).isTrue();
            assertThat(reloadedChild.matchesTokenHash("wrong-hash")).isFalse();
            assertThat(reloadedChild.matchesJti("jti-child")).isTrue();
            assertThat(reloadedChild.getFamily().getId()).isEqualTo(familyId);
        });
    }

    @Test
    @DisplayName("persists restaurant and dish with allergen element collection")
    void persistsRestaurantAndDish() {
        Instant now = Instant.parse("2026-01-01T10:00:00Z");

        transactionTemplate.executeWithoutResult(status -> {
            Restaurant restaurant = new Restaurant("R9001", "Entity Restaurant", "Bengaluru", "Indian",
                    "Safe description", new BigDecimal("12.971599"), new BigDecimal("77.594566"),
                    new BigDecimal("4.5"), "10:00-22:00", LocalTime.of(10, 0), LocalTime.of(22, 0), false, true,
                    (short) 2, now, now, now);
            entityManager.persist(restaurant);

            Dish dish = new Dish("D9001", restaurant, "Paneer Tikka", VegType.VEG, true, (short) 2,
                    new BigDecimal("250.50"), (short) 15, new BigDecimal("4.6"), true, now, now, now);
            dish.addAllergen(Allergen.DAIRY);
            dish.addAllergen(Allergen.GLUTEN);
            entityManager.persist(dish);
            entityManager.flush();
            entityManager.clear();

            Dish reloaded = entityManager.find(Dish.class, "D9001");
            assertThat(reloaded).isNotNull();
            assertThat(reloaded.getRestaurant().getId()).isEqualTo("R9001");
            assertThat(reloaded.getVegType()).isEqualTo(VegType.VEG);
            assertThat(reloaded.getPrice()).isEqualByComparingTo("250.50");
            assertThat(reloaded.getAllergens()).containsExactlyInAnyOrder(Allergen.DAIRY, Allergen.GLUTEN);
        });

        assertThat(jdbcTemplate.queryForObject("SELECT veg_type FROM dishes WHERE id = 'D9001'", String.class))
                .isEqualTo("veg");
        assertThat(jdbcTemplate.queryForList("SELECT allergen FROM dish_allergens WHERE dish_id = 'D9001' ORDER BY allergen", String.class))
                .containsExactly("dairy", "gluten");
    }

    @Test
    @DisplayName("persists cart, cart item, order aggregate, status history, and dataset import run")
    void persistsOrderFlowAndDatasetRun() {
        UUID userId = UUID.fromString("10000000-0000-0000-0000-000000000004");
        UUID cartId = UUID.fromString("10000000-0000-0000-0000-000000000014");
        UUID cartItemId = UUID.fromString("10000000-0000-0000-0000-000000000024");
        UUID orderId = UUID.fromString("10000000-0000-0000-0000-000000000034");
        UUID orderItemId = UUID.fromString("10000000-0000-0000-0000-000000000044");
        UUID historyId = UUID.fromString("10000000-0000-0000-0000-000000000054");
        UUID importId = UUID.fromString("10000000-0000-0000-0000-000000000064");
        Instant now = Instant.parse("2026-01-01T10:00:00Z");

        transactionTemplate.executeWithoutResult(status -> {
            AppUser user = persistUser(userId, "order-user@example.com", "Order User", "9999999994", now);
            Restaurant restaurant = new Restaurant("R9002", "Order Restaurant", "Bengaluru", "Indian",
                    "Desc", new BigDecimal("12.971599"), new BigDecimal("77.594566"), new BigDecimal("4.2"),
                    "10:00-22:00", LocalTime.of(10, 0), LocalTime.of(22, 0), false, true, (short) 2, now, now, now);
            entityManager.persist(restaurant);
            Dish dish = new Dish("D9002", restaurant, "Dish 2", VegType.NONVEG, false, (short) 3,
                    new BigDecimal("300.00"), (short) 20, new BigDecimal("4.1"), true, now, now, now);
            dish.addAllergen(Allergen.EGG);
            entityManager.persist(dish);

            Cart cart = new Cart(cartId, user, CartStatus.ACTIVE, now, now);
            entityManager.persist(cart);
            CartItem cartItem = new CartItem(cartItemId, cart, dish, 2, new BigDecimal("300.00"), now, now);
            entityManager.persist(cartItem);

            DeliveryAddress address = new DeliveryAddress(UUID.fromString("10000000-0000-0000-0000-000000000074"),
                    user, "Home", "Line 1", null, "Bengaluru", "Karnataka", "560001",
                    new BigDecimal("12.971599"), new BigDecimal("77.594566"), "9999999994", true, true, now, now);
            entityManager.persist(address);

            CheckoutGroup checkoutGroup = new CheckoutGroup(
                    orderId, user, cart, 0L,
                    new BigDecimal("600.00"), new BigDecimal("40.00"),
                    new BigDecimal("30.00"), new BigDecimal("670.00"),
                    "INR", now, now);
            entityManager.persist(checkoutGroup);
            entityManager.flush();

            CustomerOrder order = new CustomerOrder(orderId, user, restaurant, restaurant.getName(), restaurant.getCity(),
                    restaurant.getCuisine(), restaurant.getLat(), restaurant.getLng(), address, address.getLabel(),
                    address.getLine1(), address.getLine2(), address.getCity(), address.getState(),
                    address.getPostalCode(), address.getLat(), address.getLng(), address.getContactPhone(),
                    OrderStatus.PLACED, PaymentStatus.NOT_REQUIRED, new BigDecimal("600.00"), new BigDecimal("40.00"),
                    new BigDecimal("30.00"), new BigDecimal("0.00"), new BigDecimal("670.00"), "INR", "No onion",
                    UUID.fromString("10000000-0000-0000-0000-000000000084"), now.plusSeconds(600), null, 0L, now, null,
                    null, now, now, checkoutGroup);
            entityManager.persist(order);

            OrderItem orderItem = new OrderItem(orderItemId, order, dish, dish.getName(), dish.getVegType(),
                    dish.isJainFriendly(), dish.getSpiceLevel(), new BigDecimal("300.00"), 2, new BigDecimal("600.00"));
            orderItem.addAllergenSnapshot(Allergen.EGG);
            entityManager.persist(orderItem);

            OrderStatusHistory history = new OrderStatusHistory(historyId, order, null, OrderStatus.PLACED,
                    OrderActorType.SYSTEM, null, "Order placed", now);
            entityManager.persist(history);

            DatasetImportRun run = new DatasetImportRun(importId, "twiggy_genie_v1", "v1", DatasetSourceFormat.JSON,
                    "a".repeat(64), DatasetImportMode.DRY_RUN, DatasetImportRunStatus.SUCCESS, 120, 3000, 100, now,
                    now.plusSeconds(5), null);
            entityManager.persist(run);
            entityManager.flush();
            entityManager.clear();

            CustomerOrder reloadedOrder = entityManager.find(CustomerOrder.class, orderId);
            OrderItem reloadedItem = entityManager.find(OrderItem.class, orderItemId);
            Cart reloadedCart = entityManager.find(Cart.class, cartId);
            DatasetImportRun reloadedRun = entityManager.find(DatasetImportRun.class, importId);

            assertThat(reloadedOrder).isNotNull();
            assertThat(reloadedOrder.getStatus()).isEqualTo(OrderStatus.PLACED);
            assertThat(reloadedOrder.getGrandTotal()).isEqualByComparingTo("670.00");
            assertThat(reloadedOrder.getRestaurantNameSnapshot()).isEqualTo("Order Restaurant");
            assertThat(reloadedItem.getAllergensSnapshot()).containsExactly(Allergen.EGG);
            assertThat(reloadedItem.getVegTypeSnapshot()).isEqualTo(VegType.NONVEG);
            assertThat(reloadedCart.getVersion()).isGreaterThanOrEqualTo(0L);
            assertThat(reloadedRun.getStatus()).isEqualTo(DatasetImportRunStatus.SUCCESS);
        });

        assertThat(jdbcTemplate.queryForObject("SELECT currency FROM customer_orders WHERE id = ?", String.class, orderId))
                .isEqualTo("INR");
        assertThat(jdbcTemplate.queryForObject("SELECT to_status FROM order_status_history WHERE id = ?", String.class, historyId))
                .isEqualTo("PLACED");
    }

    @Test
    @DisplayName("Cart version is Hibernate-managed on insert and increments on update")
    void cartOptimisticLocking() {
        UUID userId = UUID.fromString("10000000-0000-0000-0000-000000000005");
        UUID cartId = UUID.fromString("10000000-0000-0000-0000-000000000015");
        Instant now = Instant.parse("2026-01-01T10:00:00Z");

        transactionTemplate.executeWithoutResult(status -> {
            AppUser user = persistUser(userId, "cart-version@example.com", "Cart Version User", "9999999995", now);
            Cart cart = new Cart(cartId, user, CartStatus.ACTIVE, now, now);
            entityManager.persist(cart);
            entityManager.flush();
            entityManager.clear();

            assertThat(entityManager.find(Cart.class, cartId).getVersion()).isZero();
        });

        transactionTemplate.executeWithoutResult(status -> {
            Cart cart = entityManager.find(Cart.class, cartId);
            cart.updateStatus(CartStatus.ABANDONED);
            entityManager.flush();
            entityManager.clear();

            Cart reloaded = entityManager.find(Cart.class, cartId);
            assertThat(reloaded.getVersion()).isPositive();
            assertThat(reloaded.getStatus()).isEqualTo(CartStatus.ABANDONED);
        });
    }

    @Test
    @DisplayName("lifecycle validation rejects entities without an application-assigned identifier")
    void rejectsMissingAssignedIdentifier() {
        Instant now = Instant.parse("2026-01-01T10:00:00Z");
        AppUser invalid = new AppUser(null, "missing-id@example.com", "hashed-password", "Missing Id",
                null, AccountStatus.ACTIVE, false, now, now);

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> entityManager.persist(invalid)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AppUser requires an application-assigned identifier");
    }

    private AppUser persistUser(UUID userId, String email, String displayName, String phone, Instant now) {
        AppUser user = new AppUser(userId, email, "hashed-password", displayName, phone, AccountStatus.ACTIVE, false, now, now);
        user.addRole(UserRole.ROLE_CUSTOMER);
        entityManager.persist(user);
        return user;
    }
}
