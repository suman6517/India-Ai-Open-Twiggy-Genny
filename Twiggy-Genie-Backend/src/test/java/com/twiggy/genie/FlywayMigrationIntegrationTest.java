package com.twiggy.genie;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class FlywayMigrationIntegrationTest {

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
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("context loads and Flyway applies all expected migrations successfully")
    void flywayMigrationsApplied() {
        assertThat(jdbcTemplate).isNotNull();

        List<Integer> versions = jdbcTemplate.queryForList(
                "SELECT version::int FROM flyway_schema_history WHERE success = true ORDER BY installed_rank",
                Integer.class);

        assertThat(versions).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16);

        List<Boolean> successes = jdbcTemplate.queryForList(
                "SELECT success FROM flyway_schema_history WHERE version IS NOT NULL",
                Boolean.class);
        assertThat(successes).isNotEmpty().doesNotContain(false);
    }

    @Test
    @DisplayName("V8 and V9 preserve existing cart and order data")
    void v8PreservesExistingCartData() {
        String dbName = "migration_v8_" + UUID.randomUUID().toString().replace("-", "");
        jdbcTemplate.execute("CREATE DATABASE " + dbName);

        String baseUrl = postgres.getJdbcUrl();
        int slash = baseUrl.lastIndexOf('/');
        int query = baseUrl.indexOf('?', slash);
        String migrationUrl = baseUrl.substring(0, slash + 1) + dbName
                + (query >= 0 ? baseUrl.substring(query) : "");
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                migrationUrl, postgres.getUsername(), postgres.getPassword());

        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion("7"))
                .load()
                .migrate();
        JdbcTemplate migrationJdbc = new JdbcTemplate(dataSource);

        UUID userId = UUID.fromString("00000000-0000-0000-0000-000000000901");
        UUID cartId = UUID.fromString("00000000-0000-0000-0000-000000000902");
        UUID cartItemId = UUID.fromString("00000000-0000-0000-0000-000000000903");
        UUID orderId = UUID.fromString("00000000-0000-0000-0000-000000000904");
        UUID orderItemId = UUID.fromString("00000000-0000-0000-0000-000000000905");
        UUID confirmationId = UUID.fromString("00000000-0000-0000-0000-000000000906");
        migrationJdbc.update("""
                INSERT INTO app_users (id, email, password_hash, display_name, phone,
                    status, email_verified, created_at, updated_at)
                VALUES (?, 'migration-user@example.com', 'hash', 'Migration User', '9111111111',
                    'ACTIVE', false, NOW(), NOW())
                """, userId);
        migrationJdbc.update("""
                INSERT INTO restaurants (id, name, city, cuisine, description, lat, lng, rating,
                    open_hours, open_time, close_time, closes_next_day, is_open, price_band,
                    created_at, updated_at)
                VALUES ('R9001', 'Migration Restaurant', 'Bengaluru', 'Indian', 'Desc',
                    12.971599, 77.594566, 4.2, '10:00-22:00', '10:00', '22:00', false, true, 2,
                    NOW(), NOW())
                """);
        migrationJdbc.update("""
                INSERT INTO dishes (id, restaurant_id, name, veg_type, jain_friendly,
                    spice_level, price, prep_minutes, rating, is_available, created_at, updated_at)
                VALUES ('D9001', 'R9001', 'Migration Dish', 'veg', false, 2, 199.00,
                    15, 4.0, true, NOW(), NOW())
                """);
        migrationJdbc.update("""
                INSERT INTO carts (id, user_id, restaurant_id, status, version, created_at, updated_at)
                VALUES (?, ?, 'R9001', 'ACTIVE', 0, NOW(), NOW())
                """, cartId, userId);
        migrationJdbc.update("""
                INSERT INTO cart_items (id, cart_id, dish_id, quantity, unit_price_snapshot,
                    created_at, updated_at)
                VALUES (?, ?, 'D9001', 2, 199.00, NOW(), NOW())
                """, cartItemId, cartId);
        migrationJdbc.update("""
                INSERT INTO customer_orders (
                    id, user_id, restaurant_id, restaurant_name_snapshot,
                    restaurant_city_snapshot, restaurant_cuisine_snapshot,
                    restaurant_lat_snapshot, restaurant_lng_snapshot,
                    delivery_line1_snapshot, delivery_city_snapshot,
                    status, payment_status, item_total, delivery_fee, taxes,
                    discount_total, grand_total, currency, confirmation_id,
                    confirmation_expires_at, cart_version, placed_at, created_at, updated_at)
                VALUES (?, ?, 'R9001', 'Migration Restaurant', 'Bengaluru', 'Indian',
                    12.971599, 77.594566, '1 Main Road', 'Bengaluru',
                    'PLACED', 'NOT_REQUIRED', 398.00, 0.00, 0.00,
                    0.00, 398.00, 'INR', ?, NOW() + INTERVAL '15 minutes', 0, NOW(), NOW(), NOW())
                """, orderId, userId, confirmationId);
        migrationJdbc.update("""
                INSERT INTO order_items (id, order_id, dish_id, dish_name_snapshot,
                    veg_type_snapshot, jain_friendly_snapshot, spice_level_snapshot,
                    unit_price, quantity, line_total)
                VALUES (?, ?, 'D9001', 'Migration Dish', 'veg', false, 2, 199.00, 2, 398.00)
                """, orderItemId, orderId);

        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .migrate();

        assertThat(migrationJdbc.queryForObject(
                "SELECT COUNT(*) FROM carts WHERE id = ?", Long.class, cartId)).isEqualTo(1);
        assertThat(migrationJdbc.queryForObject(
                "SELECT status FROM carts WHERE id = ?", String.class, cartId)).isEqualTo("ACTIVE");
        assertThat(migrationJdbc.queryForObject(
                "SELECT version FROM carts WHERE id = ?", Long.class, cartId)).isZero();
        assertThat(migrationJdbc.queryForObject(
                "SELECT COUNT(*) FROM cart_items WHERE id = ?", Long.class, cartItemId)).isEqualTo(1);
        assertThat(migrationJdbc.queryForObject(
                "SELECT dish_id FROM cart_items WHERE id = ?", String.class, cartItemId))
                .isEqualTo("D9001");
        assertThat(migrationJdbc.queryForObject(
                "SELECT quantity FROM cart_items WHERE id = ?", Integer.class, cartItemId))
                .isEqualTo(2);
        assertThat(migrationJdbc.queryForObject(
                "SELECT unit_price_snapshot FROM cart_items WHERE id = ?",
                BigDecimal.class, cartItemId)).isEqualByComparingTo("199.00");
        assertThat(migrationJdbc.queryForObject(
                "SELECT COUNT(*) FROM customer_orders WHERE id = ?", Long.class, orderId)).isEqualTo(1);
        assertThat(migrationJdbc.queryForObject(
                "SELECT checkout_group_id FROM customer_orders WHERE id = ?",
                UUID.class, orderId)).isEqualTo(orderId);
        assertThat(migrationJdbc.queryForObject(
                "SELECT COUNT(*) FROM checkout_groups WHERE id = ?", Long.class, orderId)).isEqualTo(1);
        assertThat(migrationJdbc.queryForObject(
                "SELECT grand_total FROM checkout_groups WHERE id = ?",
                BigDecimal.class, orderId)).isEqualByComparingTo("398.00");
        assertThat(migrationJdbc.queryForObject(
                "SELECT delivery_line1_snapshot FROM checkout_groups WHERE id = ?",
                String.class, orderId)).isEqualTo("1 Main Road");
        assertThat(migrationJdbc.queryForObject(
                "SELECT orders_created_at IS NOT NULL FROM checkout_groups WHERE id = ?",
                Boolean.class, orderId)).isTrue();
        assertThat(migrationJdbc.queryForObject(
                "SELECT COUNT(*) FROM order_items WHERE id = ?", Long.class, orderItemId)).isEqualTo(1);
        assertThat(migrationJdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'carts'
                """, String.class)).doesNotContain("restaurant_id");
        assertThat(migrationJdbc.queryForList("""
                SELECT constraint_name FROM information_schema.table_constraints
                WHERE table_schema = 'public' AND table_name = 'carts'
                """, String.class)).doesNotContain("fk_carts_restaurant_id__restaurants_id");
    }

    @Test
    @DisplayName("all expected public tables exist")
    void allExpectedTablesExist() {
        List<String> tables = jdbcTemplate.queryForList(
                """
                SELECT table_name
                FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
                """,
                String.class);

        assertThat(tables).contains(
                "app_users",
                "user_roles",
                "user_profiles",
                "user_allergens",
                "delivery_addresses",
                "refresh_token_families",
                "refresh_tokens",
                "restaurants",
                "dishes",
                "dish_allergens",
                "carts",
                "cart_items",
                "customer_orders",
                "order_items",
                "order_item_allergens",
                "order_status_history",
                "dataset_import_runs",
                "checkout_groups",
                "checkout_group_items",
                "payment_attempts",
                "payment_webhook_events",
                "refunds",
                "restaurant_operators");
    }

    @Test
    @DisplayName("primary keys, required unique constraints, and key foreign keys exist")
    void keyConstraintsExist() {
        Set<String> primaryKeyTables = new HashSet<>(jdbcTemplate.queryForList(
                """
                SELECT table_name
                FROM information_schema.table_constraints
                WHERE table_schema = 'public' AND constraint_type = 'PRIMARY KEY'
                """,
                String.class));

        assertThat(primaryKeyTables).contains(
                "app_users",
                "user_roles",
                "user_profiles",
                "user_allergens",
                "delivery_addresses",
                "refresh_token_families",
                "refresh_tokens",
                "restaurants",
                "dishes",
                "dish_allergens",
                "carts",
                "cart_items",
                "customer_orders",
                "order_items",
                "order_item_allergens",
                "order_status_history",
                "dataset_import_runs",
                "checkout_groups",
                "checkout_group_items",
                "payment_attempts",
                "payment_webhook_events",
                "refunds",
                "restaurant_operators");

        Set<String> uniqueConstraintNames = new HashSet<>(jdbcTemplate.queryForList(
                """
                SELECT constraint_name
                FROM information_schema.table_constraints
                WHERE table_schema = 'public' AND constraint_type = 'UNIQUE'
                """,
                String.class));

        assertThat(uniqueConstraintNames).contains(
                "uk_app_users_email",
                "uk_refresh_tokens_token_hash",
                "uk_refresh_tokens_jti",
                "uk_customer_orders_confirmation_id",
                "uk_cart_items_cart_id_dish_id");

        Set<String> foreignKeyNames = new HashSet<>(jdbcTemplate.queryForList(
                """
                SELECT constraint_name
                FROM information_schema.table_constraints
                WHERE table_schema = 'public' AND constraint_type = 'FOREIGN KEY'
                """,
                String.class));

        assertThat(foreignKeyNames).contains(
                "fk_user_roles_user_id__app_users_id",
                "fk_user_profiles_user_id__app_users_id",
                "fk_user_allergens_user_id__app_users_id",
                "fk_delivery_addresses_user_id__app_users_id",
                "fk_refresh_token_families_user_id__app_users_id",
                "fk_refresh_tokens_family_id__refresh_token_families_id",
                "fk_refresh_tokens_user_id__app_users_id",
                "fk_refresh_tokens_parent_token_id__refresh_tokens_id",
                "fk_refresh_tokens_replaced_by_token_id__refresh_tokens_id",
                "fk_dishes_restaurant_id__restaurants_id",
                "fk_dish_allergens_dish_id__dishes_id",
                "fk_carts_user_id__app_users_id",
                "fk_cart_items_cart_id__carts_id",
                "fk_cart_items_dish_id__dishes_id",
                "fk_customer_orders_user_id__app_users_id",
                "fk_customer_orders_restaurant_id__restaurants_id",
                "fk_customer_orders_delivery_address_id__delivery_addresses_id",
                "fk_order_items_order_id__customer_orders_id",
                "fk_order_items_dish_id__dishes_id",
                "fk_order_item_allergens_order_item_id__order_items_id",
                "fk_order_status_history_order_id__customer_orders_id",
                "fk_order_status_history_changed_by_user_id__app_users_id",
                "fk_customer_orders_checkout_group_id__checkout_groups_id",
                "fk_checkout_groups_delivery_address_id__delivery_addresses_id",
                "fk_checkout_group_items_group_id__checkout_groups_id",
                "fk_checkout_group_items_restaurant_id__restaurants_id",
                "fk_checkout_group_items_dish_id__dishes_id",
                "fk_payment_attempts_checkout_group_id__checkout_groups_id",
                "fk_payment_attempts_user_id__app_users_id",
                "fk_refunds_payment_attempt_id__payment_attempts_id",
                "fk_refunds_checkout_group_id__checkout_groups_id",
                "fk_refunds_customer_order_id__customer_orders_id",
                "fk_refunds_user_id__app_users_id",
                "fk_restaurant_operators_user_id__app_users_id",
                "fk_restaurant_operators_restaurant_id__restaurants_id");
    }

    @Test
    @DisplayName("partial unique indexes and important check constraints exist")
    void indexesAndCheckConstraintsExist() {
        Set<String> indexNames = new HashSet<>(jdbcTemplate.queryForList(
                """
                SELECT indexname
                FROM pg_indexes
                WHERE schemaname = 'public'
                """,
                String.class));

        assertThat(indexNames).contains(
                "uk_carts_user_id_active",
                "uk_delivery_addresses_user_default_active",
                "ix_app_users_phone_unique",
                "uk_checkout_groups_cart_id",
                "uk_customer_orders_checkout_group_restaurant",
                "uk_payment_attempts_checkout_active",
                "uk_payment_attempts_razorpay_order_id",
                "uk_refunds_order_active",
                "uk_refunds_checkout_full_active",
                "ix_order_status_history_order_sequence",
                "ix_customer_orders_status_updated_at",
                "ix_restaurant_operators_restaurant_id");

        Set<String> checkConstraintNames = new HashSet<>(jdbcTemplate.queryForList(
                """
                SELECT constraint_name
                FROM information_schema.table_constraints
                WHERE table_schema = 'public' AND constraint_type = 'CHECK'
                """,
                String.class));

        assertThat(checkConstraintNames).contains(
                "ck_carts_status",
                "ck_customer_orders_status",
                "ck_dishes_spice_level",
                "ck_dishes_price",
                "ck_restaurants_price_band",
                "ck_cart_items_quantity");
    }

    @Test
    @DisplayName("partial unique index prevents two ACTIVE carts for same user")
    void partialUniqueIndexPreventsDuplicateActiveCart() {
        UUID userId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID cartOneId = UUID.fromString("00000000-0000-0000-0000-000000000101");
        UUID cartTwoId = UUID.fromString("00000000-0000-0000-0000-000000000102");

        insertUser(userId, "cart-user@example.com", "Cart User", "9000000001");

        insertCart(cartOneId, userId, "ACTIVE", 0L);

        assertThatThrownBy(() -> insertCart(cartTwoId, userId, "ACTIVE", 0L))
                .isInstanceOf(DataIntegrityViolationException.class);

        Integer activeCartCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM carts WHERE user_id = ? AND status = 'ACTIVE'",
                Integer.class,
                userId);
        assertThat(activeCartCount).isEqualTo(1);
    }

    @Test
    @DisplayName("cart delete cascades to cart_items but dish remains; restaurant delete is restricted by dish FK")
    void cascadeAndForeignKeyBehavior() {
        UUID userId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID cartId = UUID.fromString("00000000-0000-0000-0000-000000000201");
        UUID cartItemId = UUID.fromString("00000000-0000-0000-0000-000000000301");
        String restaurantId = "R9001";
        String dishId = "D9001";

        insertUser(userId, "cascade-user@example.com", "Cascade User", "9000000002");
        insertRestaurant(restaurantId, "Cascade Restaurant");
        insertDish(dishId, restaurantId, "Cascade Dish");
        insertCart(cartId, userId, "ACTIVE", 0L);
        insertCartItem(cartItemId, cartId, dishId, 2, new BigDecimal("199.00"));

        int deletedCarts = jdbcTemplate.update("DELETE FROM carts WHERE id = ?", cartId);
        assertThat(deletedCarts).isEqualTo(1);

        Integer cartItemCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cart_items WHERE cart_id = ?",
                Integer.class,
                cartId);
        assertThat(cartItemCount).isZero();

        Integer dishCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM dishes WHERE id = ?",
                Integer.class,
                dishId);
        assertThat(dishCount).isEqualTo(1);

        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM restaurants WHERE id = ?", restaurantId))
                .isInstanceOf(DataIntegrityViolationException.class);

        Integer restaurantCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM restaurants WHERE id = ?",
                Integer.class,
                restaurantId);
        assertThat(restaurantCount).isEqualTo(1);
    }

    private void insertUser(UUID id, String email, String displayName, String phone) {
        jdbcTemplate.update(
                """
                INSERT INTO app_users (id, email, password_hash, display_name, phone, status, email_verified, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE', false, NOW(), NOW())
                """,
                id,
                email,
                "$2a$10$test-password-hash-not-a-real-secret-value",
                displayName,
                phone);
    }

    private void insertRestaurant(String id, String name) {
        jdbcTemplate.update(
                """
                INSERT INTO restaurants (
                    id, name, city, cuisine, description, lat, lng, rating,
                    open_hours, open_time, close_time, closes_next_day, is_open, price_band,
                    source_updated_at, created_at, updated_at
                )
                VALUES (?, ?, 'Bengaluru', 'Indian', 'Test restaurant', 12.971599, 77.594566, 4.2,
                        '10:00-22:00', ?, ?, false, true, 2,
                        NULL, NOW(), NOW())
                """,
                id,
                name,
                LocalTime.of(10, 0),
                LocalTime.of(22, 0));
    }

    private void insertDish(String id, String restaurantId, String name) {
        jdbcTemplate.update(
                """
                INSERT INTO dishes (
                    id, restaurant_id, name, veg_type, jain_friendly, spice_level, price,
                    prep_minutes, rating, is_available, source_updated_at, created_at, updated_at
                )
                VALUES (?, ?, ?, 'veg', false, 2, 199.00,
                        15, 4.0, true, NULL, NOW(), NOW())
                """,
                id,
                restaurantId,
                name);
    }

    private void insertCart(UUID id, UUID userId, String status, long version) {
        jdbcTemplate.update(
                """
                INSERT INTO carts (id, user_id, status, version, created_at, updated_at)
                VALUES (?, ?, ?, ?, NOW(), NOW())
                """,
                id,
                userId,
                status,
                version);
    }

    private void insertCartItem(UUID id, UUID cartId, String dishId, int quantity, BigDecimal unitPriceSnapshot) {
        jdbcTemplate.update(
                """
                INSERT INTO cart_items (id, cart_id, dish_id, quantity, unit_price_snapshot, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, NOW(), NOW())
                """,
                id,
                cartId,
                dishId,
                quantity,
                unitPriceSnapshot);
    }
}
