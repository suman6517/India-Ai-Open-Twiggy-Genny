package com.twiggy.genie.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.Cart;
import com.twiggy.genie.entity.CartItem;
import com.twiggy.genie.entity.CheckoutGroup;
import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.entity.DatasetImportRun;
import com.twiggy.genie.entity.DeliveryAddress;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.OrderItem;
import com.twiggy.genie.entity.OrderStatusHistory;
import com.twiggy.genie.entity.RefreshToken;
import com.twiggy.genie.entity.RefreshTokenFamily;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.entity.UserProfile;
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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
class RepositoryIntegrationTest {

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
    private static final Pageable FIRST_PAGE = PageRequest.of(0, 10, Sort.by("id"));

    @Autowired private AppUserRepository appUserRepository;
    @Autowired private UserProfileRepository userProfileRepository;
    @Autowired private DeliveryAddressRepository deliveryAddressRepository;
    @Autowired private RefreshTokenFamilyRepository refreshTokenFamilyRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private DishRepository dishRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private CartItemRepository cartItemRepository;
    @Autowired private CustomerOrderRepository customerOrderRepository;
    @Autowired private OrderItemRepository orderItemRepository;
    @Autowired private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Autowired private DatasetImportRunRepository datasetImportRunRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE order_item_allergens, order_status_history, order_items,
                    customer_orders, cart_items, carts, dish_allergens, dishes, restaurants,
                    user_allergens, user_roles, user_profiles, delivery_addresses,
                    refresh_tokens, refresh_token_families, dataset_import_runs, app_users,
                    checkout_group_item_allergens, checkout_group_items, payment_attempts,
                    payment_webhook_events, checkout_groups
                CASCADE
                """);
    }

    @Test
    @DisplayName("AppUser email lookup is exact and email uniqueness is enforced")
    void appUserEmailLookupAndUniqueness() {
        UUID userId = uuid(1);
        persistUser(userId, "repo-user-1@example.com", "9000000001", NOW);

        assertThat(appUserRepository.findByEmail("repo-user-1@example.com"))
                .isPresent().get().extracting(AppUser::getId).isEqualTo(userId);
        assertThat(appUserRepository.existsByEmail("repo-user-1@example.com")).isTrue();
        assertThat(appUserRepository.findByEmail("missing@example.com")).isEmpty();
        assertThat(appUserRepository.existsByEmail("missing@example.com")).isFalse();

        assertThatThrownBy(() -> appUserRepository.saveAndFlush(new AppUser(
                uuid(99), "repo-user-1@example.com", "hash", "Duplicate",
                "9000000099", AccountStatus.ACTIVE, false, NOW, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("UserProfile is found by user ID via shared primary key")
    void userProfileSharedPrimaryKeyLookup() {
        UUID userId = uuid(2);
        transactionTemplate.executeWithoutResult(status -> {
            AppUser user = persistUser(userId, "repo-user-2@example.com", "9000000002", NOW);
            entityManager.persist(new UserProfile(user, DietType.VEG, "RepoCity",
                    new BigDecimal("500.00"), new BigDecimal("2000.00"), NOW, NOW));
        });

        assertThat(userProfileRepository.findByUserId(userId))
                .isPresent().get().satisfies(profile -> {
                    assertThat(profile.getUserId()).isEqualTo(userId);
                    assertThat(profile.getDietType()).isEqualTo(DietType.VEG);
                    assertThat(profile.getBudgetLimit()).isEqualByComparingTo("500.00");
                });
        assertThat(userProfileRepository.findById(userId)).isPresent();
        assertThat(userProfileRepository.findByUserId(uuid(298))).isEmpty();
    }

    @Test
    @DisplayName("DeliveryAddress filters active and default-active addresses and enforces default uniqueness")
    void deliveryAddressActiveAndDefaultFiltering() {
        UUID userId = uuid(3);
        transactionTemplate.executeWithoutResult(status -> {
            AppUser user = persistUser(userId, "repo-user-3@example.com", "9000000003", NOW);
            entityManager.persist(address(uuid(31), user, true, true));
            entityManager.persist(address(uuid(32), user, false, true));
            entityManager.persist(address(uuid(33), user, true, false));
        });

        assertThat(deliveryAddressRepository.findByUserIdAndIsActiveTrue(userId))
                .extracting(DeliveryAddress::getId)
                .containsExactlyInAnyOrder(uuid(31), uuid(32));
        assertThat(deliveryAddressRepository.findByUserIdAndIsDefaultTrueAndIsActiveTrue(userId))
                .isPresent().get().extracting(DeliveryAddress::getId).isEqualTo(uuid(31));
        assertThat(deliveryAddressRepository.findByUserIdAndIsActiveTrue(uuid(398))).isEmpty();
        assertThat(deliveryAddressRepository.findByUserIdAndIsDefaultTrueAndIsActiveTrue(uuid(398))).isEmpty();

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            AppUser user = entityManager.find(AppUser.class, userId);
            deliveryAddressRepository.saveAndFlush(address(uuid(34), user, true, true));
        })).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Refresh tokens and families support hash, JTI, ordering, and active-family lookup")
    void refreshTokenLookupAndFamilyFiltering() {
        UUID userId = uuid(4);
        UUID activeFamilyId = uuid(41);
        UUID revokedFamilyId = uuid(42);
        UUID firstTokenId = uuid(43);
        UUID secondTokenId = uuid(44);
        Instant later = NOW.plusSeconds(60);

        transactionTemplate.executeWithoutResult(status -> {
            AppUser user = persistUser(userId, "repo-user-4@example.com", "9000000004", NOW);
            RefreshTokenFamily activeFamily = new RefreshTokenFamily(activeFamilyId, user, NOW, null, null);
            RefreshTokenFamily revokedFamily = new RefreshTokenFamily(revokedFamilyId, user, NOW, NOW, "REUSE_DETECTED");
            entityManager.persist(activeFamily);
            entityManager.persist(revokedFamily);
            entityManager.persist(new RefreshToken(firstTokenId, activeFamily, user, "hash-a", "jti-a",
                    null, null, NOW, later, null, null, null, null, null));
            entityManager.persist(new RefreshToken(secondTokenId, activeFamily, user, "hash-b", "jti-b",
                    null, null, later, later.plusSeconds(3600), null, null, null, null, null));
            entityManager.persist(new RefreshToken(uuid(45), revokedFamily, user, "hash-c", "jti-c",
                    null, null, NOW, later, NOW, NOW, "REUSE_DETECTED", null, null));
        });

        assertThat(refreshTokenFamilyRepository.findByUserIdAndRevokedAtIsNull(userId))
                .extracting(RefreshTokenFamily::getId).containsExactly(activeFamilyId);
        assertThat(refreshTokenRepository.findByTokenHash("hash-a"))
                .isPresent().get().satisfies(token -> {
                    assertThat(token.getId()).isEqualTo(firstTokenId);
                    assertThat(token.matchesTokenHash("hash-a")).isTrue();
                    assertThat(token.matchesJti("jti-a")).isTrue();
                });
        assertThat(refreshTokenRepository.findByJti("jti-b"))
                .isPresent().get().extracting(RefreshToken::getId).isEqualTo(secondTokenId);
        assertThat(refreshTokenRepository.findByTokenHash("unknown")).isEmpty();
        assertThat(refreshTokenRepository.findByJti("unknown")).isEmpty();
        assertThat(refreshTokenRepository.findByFamilyIdOrderByIssuedAtAsc(activeFamilyId))
                .extracting(RefreshToken::getId).containsExactly(firstTokenId, secondTokenId);
        assertThat(refreshTokenRepository.findByFamilyIdOrderByIssuedAtAsc(uuid(499))).isEmpty();

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            AppUser user = entityManager.find(AppUser.class, userId);
            RefreshTokenFamily family = entityManager.find(RefreshTokenFamily.class, activeFamilyId);
            refreshTokenRepository.saveAndFlush(new RefreshToken(uuid(46), family, user, "hash-a", "jti-unique",
                    null, null, NOW, later, null, null, null, null, null));
        })).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Restaurant search supports open status, city, cuisine, and pagination")
    void restaurantPaginationAndFiltering() {
        persistRestaurant("RR0001", "RepoCityA", "North Indian", true, "4.5", NOW);
        persistRestaurant("RR0002", "RepoCityA", "Italian", true, "4.2", NOW.plusSeconds(1));
        persistRestaurant("RR0003", "RepoCityA", "Chinese", false, "3.9", NOW.plusSeconds(2));
        persistRestaurant("RR0004", "RepoCityB", "North Indian", true, "4.7", NOW.plusSeconds(3));
        persistRestaurant("RR0005", "RepoCityB", "Italian", false, "4.0", NOW.plusSeconds(4));

        java.time.LocalTime now = java.time.LocalTime.of(12, 0);
        Page<Restaurant> firstPage = restaurantRepository.findAll(
                RestaurantSpecifications.search(null, null, null, null, null, true, now, null),
                PageRequest.of(0, 2, Sort.by("id")));
        assertThat(firstPage.getTotalElements()).isEqualTo(3);
        assertThat(firstPage.getTotalPages()).isEqualTo(2);
        assertThat(firstPage.getContent()).extracting(Restaurant::getId).containsExactly("RR0001", "RR0002");
        assertThat(restaurantRepository.findAll(
                RestaurantSpecifications.search(null, null, null, null, null, true, now, null),
                PageRequest.of(1, 2, Sort.by("id"))).getContent())
                .extracting(Restaurant::getId).containsExactly("RR0004");

        assertThat(restaurantRepository.findAll(
                RestaurantSpecifications.search(null, "RepoCityA", null, null, null, null, now, null),
                FIRST_PAGE).getTotalElements()).isEqualTo(3);
        assertThat(restaurantRepository.findAll(
                RestaurantSpecifications.search(null, "RepoCityA", null, null, null, true, now, null),
                FIRST_PAGE).getContent())
                .extracting(Restaurant::getId).containsExactly("RR0001", "RR0002");
        assertThat(restaurantRepository.findAll(
                RestaurantSpecifications.search(null, "RepoCityA", "North Indian", null, null, true, now, null),
                FIRST_PAGE).getContent())
                .extracting(Restaurant::getId).containsExactly("RR0001");
        assertThat(restaurantRepository.findAll(
                RestaurantSpecifications.search(null, "UnknownCity", null, null, null, null, now, null),
                FIRST_PAGE)).isEmpty();
    }

    @Test
    @DisplayName("Dish queries filter by restaurant, availability, veg type, and jain friendliness")
    void dishRestaurantAvailabilityAndDietaryQueries() {
        persistRestaurant("RR0010", "RepoCityDish", "North Indian", true, "4.5", NOW);
        persistRestaurant("RR0011", "RepoCityDish", "Italian", true, "4.4", NOW);
        persistDish("RD0001", "RR0010", VegType.VEG, true, true, new BigDecimal("120.00"), NOW);
        persistDish("RD0002", "RR0010", VegType.NONVEG, false, true, new BigDecimal("220.00"), NOW);
        persistDish("RD0003", "RR0010", VegType.VEG, true, false, new BigDecimal("90.00"), NOW);
        persistDish("RD0004", "RR0011", VegType.VEG, true, true, new BigDecimal("150.00"), NOW);

        assertThat(searchDishes("RR0010", null, null, null, FIRST_PAGE).getTotalElements()).isEqualTo(3);
        assertThat(searchDishes("RR0010", true, null, null, FIRST_PAGE).getContent())
                .extracting(Dish::getId).containsExactly("RD0001", "RD0002");
        assertThat(searchDishes("RR0010", true, VegType.VEG, null, FIRST_PAGE).getContent())
                .extracting(Dish::getId).containsExactly("RD0001");
        assertThat(searchDishes("RR0010", true, null, true, FIRST_PAGE).getContent())
                .extracting(Dish::getId).containsExactly("RD0001");
        assertThat(searchDishes("RR9999", null, null, null, FIRST_PAGE)).isEmpty();

        assertThat(dishRepository.search(
                "RR0010", null, null, null, null, null, null, null,
                List.of(Allergen.DAIRY), false, List.of(Allergen.DAIRY), true,
                FIRST_PAGE).getTotalElements()).isEqualTo(3);
        assertThat(dishRepository.search(
                "RR0010", null, null, null, null, null, null, null,
                List.of(Allergen.DAIRY), true, List.of(Allergen.DAIRY), false,
                FIRST_PAGE)).isEmpty();

        assertThat(jdbcTemplate.queryForObject("SELECT restaurant_id FROM dishes WHERE id = 'RD0001'", String.class))
                .isEqualTo("RR0010");
        assertThat(jdbcTemplate.queryForList("SELECT allergen FROM dish_allergens WHERE dish_id = 'RD0001'", String.class))
                .containsExactly(Allergen.DAIRY.getDbValue());
    }

    @Test
    @DisplayName("Cart lookup enforces user ownership and preserves optimistic version")
    void activeCartLookupAndOwnership() {
        UUID user1 = uuid(6);
        UUID user2 = uuid(62);
        persistUser(user1, "repo-user-6@example.com", "9000000006", NOW);
        persistUser(user2, "repo-user-62@example.com", "9000000062", NOW);

        UUID activeCartId = uuid(61);
        transactionTemplate.executeWithoutResult(status -> {
            AppUser first = entityManager.find(AppUser.class, user1);
            AppUser second = entityManager.find(AppUser.class, user2);
            entityManager.persist(new Cart(activeCartId, first, CartStatus.ACTIVE, NOW, NOW));
            entityManager.persist(new Cart(uuid(63), first, CartStatus.CHECKED_OUT, NOW, NOW));
            entityManager.persist(new Cart(uuid(65), first, CartStatus.CHECKED_OUT,
                    NOW.plusSeconds(10), NOW.plusSeconds(10)));
            entityManager.persist(new Cart(uuid(64), second, CartStatus.ACTIVE, NOW, NOW));
        });

        assertThat(cartRepository.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(user1, CartStatus.ACTIVE))
                .isPresent().get().satisfies(cart -> {
                    assertThat(cart.getId()).isEqualTo(activeCartId);
                    assertThat(cart.getVersion()).isZero();
                });
        assertThat(cartRepository.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(user1, CartStatus.CHECKED_OUT))
                .isPresent().get().extracting(Cart::getId).isEqualTo(uuid(65));
        assertThat(cartRepository.findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(uuid(699), CartStatus.ACTIVE))
                .isEmpty();
        assertThat(cartRepository.findByIdAndUserId(activeCartId, user1)).isPresent();
        assertThat(cartRepository.findByIdAndUserId(activeCartId, user2)).isEmpty();

        transactionTemplate.executeWithoutResult(status -> {
            Cart cart = entityManager.find(Cart.class, activeCartId);
            cart.updateStatus(CartStatus.ABANDONED);
            entityManager.flush();
        });
        assertThat(cartRepository.findById(activeCartId).orElseThrow().getVersion()).isPositive();
    }

    @Test
    @DisplayName("CartItem lookup fetch-joins dish while keeping cart lazy")
    void cartItemLookupAndLazyFetchBehavior() {
        UUID userId = uuid(7);
        persistUser(userId, "repo-user-7@example.com", "9000000007", NOW);
        persistRestaurant("RR0070", "RepoCityItems", "North Indian", true, "4.5", NOW);
        persistDish("RD0071", "RR0070", VegType.VEG, true, true, new BigDecimal("120.00"), NOW);
        persistDish("RD0072", "RR0070", VegType.NONVEG, false, true, new BigDecimal("220.00"), NOW);

        UUID cartId = uuid(71);
        UUID otherCartId = uuid(72);
        transactionTemplate.executeWithoutResult(status -> {
            AppUser user = entityManager.find(AppUser.class, userId);
            Cart cart = new Cart(cartId, user, CartStatus.ACTIVE, NOW, NOW);
            Cart otherCart = new Cart(otherCartId, user, CartStatus.CHECKED_OUT, NOW, NOW);
            entityManager.persist(cart);
            entityManager.persist(otherCart);
            Dish dish1 = entityManager.find(Dish.class, "RD0071");
            Dish dish2 = entityManager.find(Dish.class, "RD0072");
            entityManager.persist(new CartItem(uuid(73), cart, dish1, 2, new BigDecimal("120.00"), NOW, NOW));
            entityManager.persist(new CartItem(uuid(74), cart, dish2, 1, new BigDecimal("220.00"), NOW, NOW));
            entityManager.persist(new CartItem(uuid(75), otherCart, dish1, 1, new BigDecimal("120.00"), NOW, NOW));
        });

        List<CartItem> items = cartItemRepository.findByCartId(cartId);
        assertThat(items).hasSize(2);
        assertThat(items).allSatisfy(item -> {
            assertThat(Hibernate.isInitialized(item.getDish())).isTrue();
            assertThat(Hibernate.isInitialized(item.getDish().getRestaurant())).isTrue();
            assertThat(Hibernate.isInitialized(item.getCart())).isFalse();
        });
        assertThat(items).extracting(item -> item.getDish().getId()).containsExactlyInAnyOrder("RD0071", "RD0072");
        assertThat(cartItemRepository.findByCartIdAndDishId(cartId, "RD0071"))
                .isPresent().get().extracting(CartItem::getQuantity).isEqualTo(2);
        assertThat(cartItemRepository.findByCartIdAndDishId(cartId, "RD9999")).isEmpty();
        assertThat(cartItemRepository.findByCartId(uuid(799))).isEmpty();
    }

    @Test
    @DisplayName("Order, order item, and status history queries respect user scope and chronological order")
    void orderUserStatusItemAndHistoryQueries() {
        UUID user1 = uuid(8);
        UUID user2 = uuid(82);
        persistUser(user1, "repo-user-8@example.com", "9000000008", NOW);
        persistUser(user2, "repo-user-82@example.com", "9000000082", NOW);
        persistRestaurant("RR0080", "RepoCityOrders", "North Indian", true, "4.5", NOW);
        persistDish("RD0081", "RR0080", VegType.VEG, true, true, new BigDecimal("120.00"), NOW);

        UUID order1 = uuid(83);
        UUID order2 = uuid(84);
        UUID order3 = uuid(85);
        transactionTemplate.executeWithoutResult(status -> {
            AppUser first = entityManager.find(AppUser.class, user1);
            AppUser second = entityManager.find(AppUser.class, user2);
            Restaurant restaurant = entityManager.find(Restaurant.class, "RR0080");
            entityManager.persist(order(order1, first, restaurant, OrderStatus.PLACED, NOW));
            entityManager.persist(order(order2, first, restaurant, OrderStatus.DELIVERED, NOW.plusSeconds(10)));
            entityManager.persist(order(order3, second, restaurant, OrderStatus.PLACED, NOW.plusSeconds(20)));

            CustomerOrder persistedOrder1 = entityManager.find(CustomerOrder.class, order1);
            Dish dish = entityManager.find(Dish.class, "RD0081");
            entityManager.persist(item(uuid(86), persistedOrder1, dish, "Veg Bowl"));
            entityManager.persist(item(uuid(87), persistedOrder1, dish, "Veg Curry"));

            entityManager.persist(new OrderStatusHistory(uuid(88), persistedOrder1, OrderStatus.PLACED,
                    OrderStatus.ACCEPTED, OrderActorType.SYSTEM, null, null, NOW.plusSeconds(30)));
            entityManager.persist(new OrderStatusHistory(uuid(87), persistedOrder1, OrderStatus.ACCEPTED,
                    OrderStatus.PREPARING, OrderActorType.SYSTEM, null, null, NOW.plusSeconds(30)));
            entityManager.persist(new OrderStatusHistory(uuid(89), persistedOrder1, null,
                    OrderStatus.PLACED, OrderActorType.CUSTOMER, first, null, NOW));
        });

        Page<CustomerOrder> userOrders = customerOrderRepository.findByUserId(
                user1, PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt")));
        assertThat(userOrders.getTotalElements()).isEqualTo(2);
        assertThat(userOrders.getContent()).extracting(CustomerOrder::getId)
                .containsExactly(order2, order1);
        assertThat(customerOrderRepository.findByIdAndUserId(order1, user1)).isPresent()
                .get().satisfies(found -> assertThat(Hibernate.isInitialized(found.getRestaurant())).isFalse());
        assertThat(customerOrderRepository.findByIdAndUserId(order1, user2)).isEmpty();
        assertThat(customerOrderRepository.findByStatus(OrderStatus.PLACED, FIRST_PAGE).getTotalElements())
                .isEqualTo(2);
        assertThat(customerOrderRepository.findByUserId(uuid(899), FIRST_PAGE)).isEmpty();

        List<OrderItem> orderItems = orderItemRepository.findByOrderIdOrderByIdAsc(order1);
        assertThat(orderItems)
                .extracting(OrderItem::getDishNameSnapshot)
                .containsExactlyInAnyOrder("Veg Bowl", "Veg Curry");
        assertThat(orderItems).allSatisfy(item -> {
            assertThat(Hibernate.isInitialized(item.getDish())).isTrue();
            assertThat(Hibernate.isInitialized(item.getOrder())).isFalse();
        });
        assertThat(orderItemRepository.findByOrderIdOrderByIdAsc(order2)).isEmpty();

        assertThat(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtAscIdAsc(order1))
                .extracting(OrderStatusHistory::getToStatus)
                .containsExactly(OrderStatus.PLACED, OrderStatus.PREPARING, OrderStatus.ACCEPTED);
        assertThat(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtAscIdAsc(order3)).isEmpty();
    }

    @Test
    @DisplayName("DatasetImportRun lookup filters by dataset name, latest start, and status")
    void datasetImportRunLookup() {
        Instant earlier = NOW;
        Instant middle = NOW.plusSeconds(60);
        Instant latest = NOW.plusSeconds(120);
        transactionTemplate.executeWithoutResult(status -> {
            entityManager.persist(importRun(uuid(91), "repo-dataset", earlier, DatasetImportRunStatus.SUCCESS));
            entityManager.persist(importRun(uuid(92), "other-dataset", middle, DatasetImportRunStatus.FAILED));
            entityManager.persist(importRun(uuid(93), "repo-dataset", latest, DatasetImportRunStatus.SUCCESS));
        });

        Page<DatasetImportRun> firstImportPage = datasetImportRunRepository.findByDatasetName(
                "repo-dataset", PageRequest.of(0, 1, Sort.by(Sort.Direction.DESC, "startedAt")));
        assertThat(firstImportPage.getTotalElements()).isEqualTo(2);
        assertThat(firstImportPage.getTotalPages()).isEqualTo(2);
        assertThat(firstImportPage.getContent()).extracting(DatasetImportRun::getId).containsExactly(uuid(93));
        assertThat(datasetImportRunRepository.findByDatasetName(
                "repo-dataset", PageRequest.of(1, 1, Sort.by(Sort.Direction.DESC, "startedAt")))
                .getContent()).extracting(DatasetImportRun::getId).containsExactly(uuid(91));
        assertThat(datasetImportRunRepository.findFirstByDatasetNameOrderByStartedAtDesc("repo-dataset"))
                .isPresent().get().extracting(DatasetImportRun::getId).isEqualTo(uuid(93));
        assertThat(datasetImportRunRepository.findByStatus(DatasetImportRunStatus.FAILED))
                .extracting(DatasetImportRun::getId).containsExactly(uuid(92));
        assertThat(datasetImportRunRepository.findByDatasetName("unknown-dataset", FIRST_PAGE)).isEmpty();
        assertThat(datasetImportRunRepository.findFirstByDatasetNameOrderByStartedAtDesc("unknown-dataset")).isEmpty();
    }

    private static UUID uuid(int suffix) {
        return UUID.fromString(String.format("20000000-0000-0000-0000-%012d", suffix));
    }

    private AppUser persistUser(UUID id, String email, String phone, Instant now) {
        return transactionTemplate.execute(status -> {
            AppUser user = new AppUser(id, email, "hashed-password", "Repo User", phone,
                    AccountStatus.ACTIVE, false, now, now);
            user.addRole(UserRole.ROLE_CUSTOMER);
            entityManager.persist(user);
            return user;
        });
    }

    private void persistRestaurant(String id, String city, String cuisine, boolean isOpen, String rating, Instant now) {
        transactionTemplate.executeWithoutResult(status -> entityManager.persist(new Restaurant(
                id, "Repo " + id, city, cuisine, "Untrusted description", new BigDecimal("12.971599"),
                new BigDecimal("77.594566"), new BigDecimal(rating), "09:00-23:00",
                LocalTime.of(9, 0), LocalTime.of(23, 0), false, isOpen, (short) 2,
                now, now, now)));
    }

    private void persistDish(String id, String restaurantId, VegType vegType, boolean jainFriendly,
                             boolean available, BigDecimal price, Instant now) {
        transactionTemplate.executeWithoutResult(status -> {
            Restaurant restaurant = entityManager.find(Restaurant.class, restaurantId);
            Dish dish = new Dish(id, restaurant, "Dish " + id, vegType, jainFriendly, (short) 2,
                    price, (short) 20, new BigDecimal("4.3"), available, now, now, now);
            dish.addAllergen(Allergen.DAIRY);
            entityManager.persist(dish);
        });
    }

    private Page<Dish> searchDishes(String restaurantId, Boolean available, VegType vegType,
                                    Boolean jainFriendly, Pageable pageable) {
        return dishRepository.search(
                restaurantId, null, vegType, jainFriendly, null, null, null, available,
                List.of(Allergen.DAIRY), true, List.of(Allergen.DAIRY), true, pageable);
    }

    private DeliveryAddress address(UUID id, AppUser user, boolean isDefault, boolean isActive) {
        return new DeliveryAddress(id, user, "Home", "Line 1", null, "RepoCity", "State", "560001",
                new BigDecimal("12.971599"), new BigDecimal("77.594566"), "9000000000",
                isDefault, isActive, NOW, NOW);
    }

    private CustomerOrder order(UUID id, AppUser user, Restaurant restaurant, OrderStatus status, Instant createdAt) {
        UUID confirmationId = UUID.nameUUIDFromBytes(("confirmation-" + id).getBytes(StandardCharsets.UTF_8));
        CheckoutGroup group = new CheckoutGroup(
                UUID.randomUUID(), user, null, 0,
                new BigDecimal("120.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("120.00"), "INR", createdAt, createdAt);
        entityManager.persist(group);
        entityManager.flush();
        return new CustomerOrder(id, user, restaurant, restaurant.getName(), restaurant.getCity(),
                restaurant.getCuisine(), restaurant.getLat(), restaurant.getLng(), null, "Home",
                "Line 1", null, "RepoCity", "State", "560001", null, null, "9000000000",
                status, PaymentStatus.NOT_REQUIRED, new BigDecimal("120.00"), BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("120.00"), "INR", null,
                confirmationId, createdAt.plusSeconds(300), null, 0, createdAt, null, null,
                createdAt, createdAt, group);
    }

    private OrderItem item(UUID id, CustomerOrder order, Dish dish, String nameSnapshot) {
        return new OrderItem(id, order, dish, nameSnapshot, dish.getVegType(), dish.isJainFriendly(),
                dish.getSpiceLevel(), dish.getPrice(), 1, dish.getPrice());
    }

    private DatasetImportRun importRun(UUID id, String datasetName, Instant startedAt, DatasetImportRunStatus status) {
        return new DatasetImportRun(id, datasetName, "v1", DatasetSourceFormat.JSON,
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                DatasetImportMode.BOOTSTRAP_INSERT_ONLY, status, 120, 3000, 100,
                startedAt, startedAt.plusSeconds(30), null);
    }
}
