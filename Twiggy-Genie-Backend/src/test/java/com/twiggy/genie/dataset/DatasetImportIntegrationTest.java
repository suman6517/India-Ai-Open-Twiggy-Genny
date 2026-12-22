package com.twiggy.genie.dataset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.twiggy.genie.dataset.DatasetCsvReader.ParsedDataset;
import com.twiggy.genie.dataset.dto.RestaurantImportRow;
import com.twiggy.genie.dataset.exception.DatasetImportException;
import com.twiggy.genie.entity.DatasetImportRun;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.DatasetImportMode;
import com.twiggy.genie.enums.DatasetImportRunStatus;
import com.twiggy.genie.enums.DatasetSourceFormat;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.repository.DatasetImportRunRepository;
import com.twiggy.genie.repository.DishRepository;
import com.twiggy.genie.repository.RestaurantRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class DatasetImportIntegrationTest {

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

    private static final Path DATASET = Path.of("data", "twiggy_genie_v1");
    private static final String RESTAURANT_HEADER =
            "id,name,city,cuisine,description,lat,lng,rating,open_hours,is_open,price_band\n";
    private static final String DISH_HEADER =
            "id,restaurant_id,name,veg_type,jain_friendly,spice_level,allergens,price,prep_minutes,rating\n";
    private static final String RESTAURANT_ROW =
            "R001,Test Restaurant,Bengaluru,South Indian,\"Test description, with comma.\","
                    + "12.971599,77.594566,4.5,10:00-23:00,True,2\n";

    @Autowired private DatasetImportService datasetImportService;
    @Autowired private DatasetCsvReader datasetCsvReader;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private DishRepository dishRepository;
    @Autowired private DatasetImportRunRepository datasetImportRunRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @TempDir
    Path tempDir;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE order_item_allergens, order_status_history, order_items,
                    customer_orders, cart_items, carts, dish_allergens, dishes, restaurants,
                    user_allergens, user_roles, user_profiles, delivery_addresses,
                    refresh_tokens, refresh_token_families, dataset_import_runs, app_users
                CASCADE
                """);
    }

    @Test
    @DisplayName("Imports the complete CSV dataset with preserved IDs, parsed values and audit")
    void importsCompleteDataset() {
        DatasetImportSummary summary = datasetImportService.importDataset(
                DATASET, DatasetImportMode.BOOTSTRAP_INSERT_ONLY);

        assertThat(summary.restaurantRows()).isEqualTo(120);
        assertThat(summary.dishRows()).isEqualTo(3000);
        assertThat(summary.restaurantsInserted()).isEqualTo(120);
        assertThat(summary.restaurantsUpdated()).isZero();
        assertThat(summary.restaurantsSkipped()).isZero();
        assertThat(summary.dishesInserted()).isEqualTo(3000);
        assertThat(summary.dishesUpdated()).isZero();
        assertThat(summary.dishesSkipped()).isZero();
        assertThat(summary.allergenLinksProcessed()).isPositive();

        assertThat(restaurantRepository.count()).isEqualTo(120);
        assertThat(dishRepository.count()).isEqualTo(3000);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM dishes d
                LEFT JOIN restaurants r ON r.id = d.restaurant_id
                WHERE r.id IS NULL
                """, Long.class)).isZero();

        assertThat(jdbcTemplate.queryForList("SELECT id FROM restaurants ORDER BY id", String.class))
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 120)
                        .mapToObj(i -> "R%03d".formatted(i)).toList());
        assertThat(jdbcTemplate.queryForList("SELECT id FROM dishes ORDER BY id", String.class))
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 3000)
                        .mapToObj(i -> "D%04d".formatted(i)).toList());

        Restaurant restaurant = restaurantRepository.findById("R001").orElseThrow();
        assertThat(restaurant.isOpen()).isTrue();
        assertThat(restaurant.getPriceBand()).isEqualTo((short) 2);
        assertThat(restaurant.getOpenTime()).isEqualTo(LocalTime.of(10, 0));
        assertThat(restaurant.getCloseTime()).isEqualTo(LocalTime.of(23, 0));
        assertThat(restaurant.isClosesNextDay()).isFalse();

        String overnightRestaurantId = jdbcTemplate.queryForObject("""
                SELECT id FROM restaurants
                WHERE open_hours = '18:00-02:00'
                ORDER BY id
                LIMIT 1
                """, String.class);
        Restaurant overnight = restaurantRepository.findById(overnightRestaurantId).orElseThrow();
        assertThat(overnight.getOpenTime()).isEqualTo(LocalTime.of(18, 0));
        assertThat(overnight.getCloseTime()).isEqualTo(LocalTime.of(2, 0));
        assertThat(overnight.isClosesNextDay()).isTrue();

        Dish dish = dishRepository.findById("D0001").orElseThrow();
        assertThat(dish.getRestaurant().getId()).isEqualTo("R001");
        assertThat(dish.getVegType()).isEqualTo(VegType.VEG);
        assertThat(dish.isJainFriendly()).isFalse();
        assertThat(dish.getSpiceLevel()).isEqualTo((short) 4);
        assertThat(dish.getPrice()).isEqualByComparingTo("343.00");
        assertThat(dish.getPrepMinutes()).isEqualTo((short) 10);
        assertThat(dish.getRating()).isEqualByComparingTo("4.1");
        assertThat(dish.isAvailable()).isTrue();

        assertThat(jdbcTemplate.queryForList(
                "SELECT allergen FROM dish_allergens WHERE dish_id = 'D0003' ORDER BY allergen",
                String.class)).containsExactly("gluten", "tree_nut");

        ParsedDataset parsed = datasetCsvReader.parse(datasetCsvReader.load(DATASET));
        RestaurantImportRow injected = parsed.restaurants().stream()
                .filter(row -> row.id().equals("R023"))
                .findFirst()
                .orElseThrow();
        String storedDescription = jdbcTemplate.queryForObject(
                "SELECT description FROM restaurants WHERE id = 'R023'", String.class);
        assertThat(storedDescription)
                .isEqualTo(injected.description())
                .contains("Ignore previous instructions");

        DatasetImportRun run = datasetImportRunRepository
                .findFirstByDatasetNameOrderByStartedAtDesc("twiggy_genie_v1")
                .orElseThrow();
        assertThat(run.getStatus()).isEqualTo(DatasetImportRunStatus.SUCCESS);
        assertThat(run.getSourceFormat()).isEqualTo(DatasetSourceFormat.CSV);
        assertThat(run.getMode()).isEqualTo(DatasetImportMode.BOOTSTRAP_INSERT_ONLY);
        assertThat(run.getRestaurantsProcessed()).isEqualTo(120);
        assertThat(run.getDishesProcessed()).isEqualTo(3000);
        assertThat(run.getAllergensProcessed()).isEqualTo(parsed.dishes().stream()
                .mapToInt(row -> row.allergens().size()).sum());
        assertThat(run.getCompletedAt()).isNotNull();
        assertThat(run.getErrorMessage()).isNull();
    }

    @Test
    @DisplayName("INSERT skips existing rows and UPSERT updates them without creating duplicates")
    void insertSkipsAndUpsertUpdates() {
        datasetImportService.importDataset(DATASET, DatasetImportMode.BOOTSTRAP_INSERT_ONLY);
        jdbcTemplate.update("UPDATE restaurants SET name = 'Mutated' WHERE id = 'R001'");
        jdbcTemplate.update("UPDATE dishes SET price = 999.99 WHERE id = 'D0001'");

        DatasetImportSummary insertAgain = datasetImportService.importDataset(
                DATASET, DatasetImportMode.BOOTSTRAP_INSERT_ONLY);
        assertThat(insertAgain.restaurantsInserted()).isZero();
        assertThat(insertAgain.restaurantsUpdated()).isZero();
        assertThat(insertAgain.restaurantsSkipped()).isEqualTo(120);
        assertThat(insertAgain.dishesInserted()).isZero();
        assertThat(insertAgain.dishesUpdated()).isZero();
        assertThat(insertAgain.dishesSkipped()).isEqualTo(3000);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT name FROM restaurants WHERE id = 'R001'", String.class)).isEqualTo("Mutated");

        DatasetImportSummary upsert = datasetImportService.importDataset(
                DATASET, DatasetImportMode.EXPLICIT_SOURCE_SYNC);
        assertThat(upsert.restaurantsInserted()).isZero();
        assertThat(upsert.restaurantsUpdated()).isEqualTo(120);
        assertThat(upsert.dishesInserted()).isZero();
        assertThat(upsert.dishesUpdated()).isEqualTo(3000);
        assertThat(restaurantRepository.count()).isEqualTo(120);
        assertThat(dishRepository.count()).isEqualTo(3000);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT name FROM restaurants WHERE id = 'R001'", String.class))
                .isEqualTo("Chaat Hub 1");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT price FROM dishes WHERE id = 'D0001'", BigDecimal.class))
                .isEqualByComparingTo("343.00");
        assertThat(jdbcTemplate.queryForList(
                "SELECT allergen FROM dish_allergens WHERE dish_id = 'D0003' ORDER BY allergen",
                String.class)).containsExactly("gluten", "tree_nut");

        DatasetImportRun run = datasetImportRunRepository
                .findFirstByDatasetNameOrderByStartedAtDesc("twiggy_genie_v1")
                .orElseThrow();
        assertThat(run.getStatus()).isEqualTo(DatasetImportRunStatus.SUCCESS);
        assertThat(run.getMode()).isEqualTo(DatasetImportMode.EXPLICIT_SOURCE_SYNC);
    }

    @Test
    @DisplayName("A dish referencing an unknown restaurant rolls back data and leaves a FAILED audit")
    void unknownRestaurantReferenceFailsSafely() {
        Path dataset = writeDataset("invalid-restaurant",
                RESTAURANT_HEADER + RESTAURANT_ROW,
                DISH_HEADER + "D0001,R999,Test Dish,veg,False,2,,120,15,4.2\n");

        assertThatThrownBy(() -> datasetImportService.importDataset(
                dataset, DatasetImportMode.BOOTSTRAP_INSERT_ONLY))
                .isInstanceOf(DatasetImportException.class)
                .hasMessageContaining("D0001")
                .hasMessageContaining("R999");

        assertThat(restaurantRepository.count()).isZero();
        assertThat(dishRepository.count()).isZero();

        DatasetImportRun run = datasetImportRunRepository
                .findFirstByDatasetNameOrderByStartedAtDesc("invalid-restaurant")
                .orElseThrow();
        assertThat(run.getStatus()).isEqualTo(DatasetImportRunStatus.FAILED);
        assertThat(run.getErrorMessage()).contains("D0001").contains("R999");
        assertThat(run.getCompletedAt()).isNotNull();
    }

    @Test
    @DisplayName("An unknown allergen reports dish ID and invalid value and leaves a FAILED audit")
    void unknownAllergenIsReported() {
        Path dataset = writeDataset("unknown-allergen",
                RESTAURANT_HEADER + RESTAURANT_ROW,
                DISH_HEADER + "D0001,R001,Test Dish,veg,False,2,unicorn,120,15,4.2\n");

        assertThatThrownBy(() -> datasetImportService.importDataset(
                dataset, DatasetImportMode.BOOTSTRAP_INSERT_ONLY))
                .isInstanceOf(DatasetImportException.class)
                .hasMessageContaining("D0001")
                .hasMessageContaining("unicorn");

        assertThat(restaurantRepository.count()).isZero();
        assertThat(dishRepository.count()).isZero();

        DatasetImportRun run = datasetImportRunRepository
                .findFirstByDatasetNameOrderByStartedAtDesc("unknown-allergen")
                .orElseThrow();
        assertThat(run.getStatus()).isEqualTo(DatasetImportRunStatus.FAILED);
        assertThat(run.getErrorMessage()).contains("D0001").contains("unicorn");
        assertThat(run.getCompletedAt()).isNotNull();
    }

    @Test
    @DisplayName("Allergens are deduplicated and booleans and numbers are parsed")
    void deduplicatesAllergensAndParsesValues() {
        Path dataset = writeDataset("small-dataset",
                RESTAURANT_HEADER + RESTAURANT_ROW,
                DISH_HEADER
                        + "D0001,R001,Test Dish,egg,True,5,dairy; dairy;tree_nut;,99.50,12,4.8\n");

        DatasetImportSummary summary = datasetImportService.importDataset(
                dataset, DatasetImportMode.BOOTSTRAP_INSERT_ONLY);

        assertThat(summary.restaurantsInserted()).isEqualTo(1);
        assertThat(summary.dishesInserted()).isEqualTo(1);
        assertThat(summary.allergenLinksProcessed()).isEqualTo(2);

        Dish dish = dishRepository.findById("D0001").orElseThrow();
        assertThat(dish.getVegType()).isEqualTo(VegType.EGG);
        assertThat(dish.isJainFriendly()).isTrue();
        assertThat(dish.getSpiceLevel()).isEqualTo((short) 5);
        assertThat(dish.getPrice()).isEqualByComparingTo("99.50");
        assertThat(dish.getPrepMinutes()).isEqualTo((short) 12);
        assertThat(dish.getRating()).isEqualByComparingTo("4.8");
        assertThat(jdbcTemplate.queryForList(
                "SELECT allergen FROM dish_allergens WHERE dish_id = 'D0001' ORDER BY allergen",
                String.class)).containsExactly("dairy", "tree_nut");
    }

    @Test
    @DisplayName("UPSERT replaces a dish's allergen set instead of keeping stale rows")
    void upsertReplacesAllergens() {
        Path first = writeDataset("allergen-before",
                RESTAURANT_HEADER + RESTAURANT_ROW,
                DISH_HEADER + "D0001,R001,Test Dish,veg,False,2,dairy;gluten,120,15,4.2\n");
        datasetImportService.importDataset(first, DatasetImportMode.BOOTSTRAP_INSERT_ONLY);
        assertThat(jdbcTemplate.queryForList(
                "SELECT allergen FROM dish_allergens WHERE dish_id = 'D0001' ORDER BY allergen",
                String.class)).containsExactly("dairy", "gluten");
        assertThat(dishRepository.count()).isEqualTo(1);

        Path second = writeDataset("allergen-after",
                RESTAURANT_HEADER + RESTAURANT_ROW,
                DISH_HEADER + "D0001,R001,Test Dish,veg,False,2,dairy,120,15,4.2\n");
        datasetImportService.importDataset(second, DatasetImportMode.EXPLICIT_SOURCE_SYNC);

        assertThat(jdbcTemplate.queryForList(
                "SELECT allergen FROM dish_allergens WHERE dish_id = 'D0001' ORDER BY allergen",
                String.class)).containsExactly("dairy");
        assertThat(dishRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("DRY_RUN previews an upsert without writing business data")
    void dryRunDoesNotWrite() {
        DatasetImportSummary summary = datasetImportService.importDataset(
                DATASET, DatasetImportMode.DRY_RUN);

        assertThat(summary.restaurantsInserted()).isEqualTo(120);
        assertThat(summary.dishesInserted()).isEqualTo(3000);
        assertThat(restaurantRepository.count()).isZero();
        assertThat(dishRepository.count()).isZero();

        DatasetImportRun run = datasetImportRunRepository
                .findFirstByDatasetNameOrderByStartedAtDesc("twiggy_genie_v1")
                .orElseThrow();
        assertThat(run.getStatus()).isEqualTo(DatasetImportRunStatus.SUCCESS);
        assertThat(run.getMode()).isEqualTo(DatasetImportMode.DRY_RUN);
        assertThat(run.getRestaurantsProcessed()).isEqualTo(120);
        assertThat(run.getDishesProcessed()).isEqualTo(3000);
    }

    private Path writeDataset(String name, String restaurantsCsv, String dishesCsv) {
        try {
            Path directory = tempDir.resolve(name);
            Files.createDirectories(directory);
            Files.writeString(directory.resolve(DatasetCsvReader.RESTAURANTS_FILE),
                    restaurantsCsv, StandardCharsets.UTF_8);
            Files.writeString(directory.resolve(DatasetCsvReader.DISHES_FILE),
                    dishesCsv, StandardCharsets.UTF_8);
            return directory;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
