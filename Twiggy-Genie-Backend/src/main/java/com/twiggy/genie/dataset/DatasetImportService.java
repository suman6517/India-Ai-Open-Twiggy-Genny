package com.twiggy.genie.dataset;

import com.twiggy.genie.dataset.DatasetCsvReader.DatasetSource;
import com.twiggy.genie.dataset.DatasetCsvReader.ParsedDataset;
import com.twiggy.genie.dataset.dto.DishImportRow;
import com.twiggy.genie.dataset.dto.RestaurantImportRow;
import com.twiggy.genie.dataset.exception.DatasetImportException;
import com.twiggy.genie.entity.DatasetImportRun;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.enums.DatasetImportMode;
import com.twiggy.genie.enums.DatasetImportRunStatus;
import com.twiggy.genie.enums.DatasetSourceFormat;
import com.twiggy.genie.repository.DishRepository;
import com.twiggy.genie.repository.RestaurantRepository;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Imports the CSV dataset into PostgreSQL.
 *
 * <p>Restaurant/dish writes are atomic: either the whole data import commits or
 * it rolls back. Audit rows are written by {@link DatasetImportAuditService} in
 * separate transactions so failures remain visible.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DatasetImportService {

    private static final String DATASET_VERSION = "v1";
    private static final int MAX_DATASET_NAME_LENGTH = 100;
    private static final int MAX_ERROR_MESSAGE_LENGTH = 4000;

    private final DatasetCsvReader datasetCsvReader;
    private final DatasetImportAuditService auditService;
    private final RestaurantRepository restaurantRepository;
    private final DishRepository dishRepository;
    private final TransactionTemplate transactionTemplate;

    /**
     * Imports the dataset directory using the requested mode.
     *
     * <p>{@code BOOTSTRAP_INSERT_ONLY} inserts missing rows and skips existing
     * ones. {@code EXPLICIT_SOURCE_SYNC} inserts or updates rows from the CSV
     * without deleting anything. {@code DRY_RUN} validates and previews an
     * upsert without writing business data.
     */
    public DatasetImportSummary importDataset(Path datasetDirectory, DatasetImportMode mode) {
        Objects.requireNonNull(datasetDirectory, "datasetDirectory must not be null");
        Objects.requireNonNull(mode, "mode must not be null");

        DatasetSource source = datasetCsvReader.load(datasetDirectory);
        String datasetName = datasetName(datasetDirectory);
        Instant startedAt = Instant.now();
        UUID importRunId = UUID.randomUUID();
        DatasetImportRun started = new DatasetImportRun(
                importRunId,
                datasetName,
                DATASET_VERSION,
                DatasetSourceFormat.CSV,
                source.checksumSha256(),
                mode,
                DatasetImportRunStatus.STARTED,
                0,
                0,
                0,
                startedAt,
                null,
                null);
        auditService.start(started);

        DatasetImportSummary summary;
        try {
            ParsedDataset parsed = datasetCsvReader.parse(source);
            summary = switch (mode) {
                case DRY_RUN -> dryRun(parsed, importRunId, startedAt);
                case BOOTSTRAP_INSERT_ONLY, EXPLICIT_SOURCE_SYNC -> Objects.requireNonNull(
                        transactionTemplate.execute(status -> write(parsed, mode, importRunId, startedAt)),
                        "Dataset import transaction returned no summary");
            };
        } catch (RuntimeException ex) {
            persistFailureAudit(started, ex);
            throw ex;
        }

        auditService.finish(started, DatasetImportRunStatus.SUCCESS, summary.restaurantRows(),
                summary.dishRows(), summary.allergenLinksProcessed(), null);
        log.info("Dataset import {} [{}] completed: restaurants inserted={}, updated={}, skipped={}; "
                        + "dishes inserted={}, updated={}, skipped={}; allergen links={}; duration={}",
                importRunId, mode,
                summary.restaurantsInserted(), summary.restaurantsUpdated(), summary.restaurantsSkipped(),
                summary.dishesInserted(), summary.dishesUpdated(), summary.dishesSkipped(),
                summary.allergenLinksProcessed(), summary.duration());
        return summary;
    }

    private DatasetImportSummary write(ParsedDataset parsed, DatasetImportMode mode,
                                       UUID importRunId, Instant startedAt) {
        Instant now = Instant.now();
        Map<String, Restaurant> restaurantsById = new LinkedHashMap<>();
        restaurantRepository.findAllById(parsed.restaurantIds())
                .forEach(restaurant -> restaurantsById.put(restaurant.getId(), restaurant));

        int restaurantsInserted = 0;
        int restaurantsUpdated = 0;
        int restaurantsSkipped = 0;
        for (RestaurantImportRow row : parsed.restaurants()) {
            Restaurant existing = restaurantsById.get(row.id());
            if (existing == null) {
                Restaurant saved = restaurantRepository.save(toRestaurant(row, null, now));
                restaurantsById.put(row.id(), saved);
                restaurantsInserted++;
            } else if (mode == DatasetImportMode.EXPLICIT_SOURCE_SYNC) {
                Restaurant saved = restaurantRepository.save(toRestaurant(row, existing, now));
                restaurantsById.put(row.id(), saved);
                restaurantsUpdated++;
            } else {
                restaurantsSkipped++;
            }
        }
        // Dishes have a foreign key to restaurants, so restaurant inserts must
        // reach the database before any dish insert.
        restaurantRepository.flush();

        Set<String> referencedRestaurantIds = new LinkedHashSet<>();
        parsed.dishes().forEach(dish -> referencedRestaurantIds.add(dish.restaurantId()));
        Set<String> unresolved = new LinkedHashSet<>(referencedRestaurantIds);
        unresolved.removeAll(restaurantsById.keySet());
        if (!unresolved.isEmpty()) {
            restaurantRepository.findAllById(unresolved)
                    .forEach(restaurant -> restaurantsById.put(restaurant.getId(), restaurant));
        }
        for (DishImportRow row : parsed.dishes()) {
            if (!restaurantsById.containsKey(row.restaurantId())) {
                throw new DatasetImportException(DatasetCsvReader.DISHES_FILE + ": dish " + row.id()
                        + " references unknown restaurant " + row.restaurantId());
            }
        }

        Map<String, Dish> dishesById = new LinkedHashMap<>();
        if (!parsed.dishes().isEmpty()) {
            dishRepository.findAllByIdIn(parsed.dishIds())
                    .forEach(dish -> dishesById.put(dish.getId(), dish));
        }

        int dishesInserted = 0;
        int dishesUpdated = 0;
        int dishesSkipped = 0;
        int allergenLinksProcessed = 0;
        for (DishImportRow row : parsed.dishes()) {
            Dish existing = dishesById.get(row.id());
            if (existing == null) {
                Dish saved = dishRepository.save(toDish(row, restaurantsById.get(row.restaurantId()), null, now));
                dishesById.put(row.id(), saved);
                dishesInserted++;
                allergenLinksProcessed += row.allergens().size();
            } else if (mode == DatasetImportMode.EXPLICIT_SOURCE_SYNC) {
                Dish saved = dishRepository.save(
                        toDish(row, restaurantsById.get(row.restaurantId()), existing, now));
                dishesById.put(row.id(), saved);
                dishesUpdated++;
                allergenLinksProcessed += row.allergens().size();
            } else {
                dishesSkipped++;
            }
        }

        return new DatasetImportSummary(
                importRunId,
                mode,
                parsed.restaurants().size(),
                parsed.dishes().size(),
                restaurantsInserted,
                restaurantsUpdated,
                restaurantsSkipped,
                dishesInserted,
                dishesUpdated,
                dishesSkipped,
                allergenLinksProcessed,
                Duration.between(startedAt, Instant.now()));
    }

    private DatasetImportSummary dryRun(ParsedDataset parsed, UUID importRunId, Instant startedAt) {
        Set<String> existingRestaurantIds = new LinkedHashSet<>();
        restaurantRepository.findAllById(parsed.restaurantIds())
                .forEach(restaurant -> existingRestaurantIds.add(restaurant.getId()));

        Set<String> existingDishIds = new LinkedHashSet<>();
        if (!parsed.dishes().isEmpty()) {
            dishRepository.findAllById(parsed.dishIds())
                    .forEach(dish -> existingDishIds.add(dish.getId()));
        }

        Set<String> knownRestaurantIds = new LinkedHashSet<>(existingRestaurantIds);
        knownRestaurantIds.addAll(parsed.restaurantIds());
        for (DishImportRow row : parsed.dishes()) {
            if (!knownRestaurantIds.contains(row.restaurantId())) {
                throw new DatasetImportException(DatasetCsvReader.DISHES_FILE + ": dish " + row.id()
                        + " references unknown restaurant " + row.restaurantId());
            }
        }

        int restaurantsInserted = 0;
        int restaurantsUpdated = 0;
        for (RestaurantImportRow row : parsed.restaurants()) {
            if (existingRestaurantIds.contains(row.id())) {
                restaurantsUpdated++;
            } else {
                restaurantsInserted++;
            }
        }
        int dishesInserted = 0;
        int dishesUpdated = 0;
        int allergenLinksProcessed = 0;
        for (DishImportRow row : parsed.dishes()) {
            if (existingDishIds.contains(row.id())) {
                dishesUpdated++;
            } else {
                dishesInserted++;
            }
            allergenLinksProcessed += row.allergens().size();
        }

        return new DatasetImportSummary(
                importRunId,
                DatasetImportMode.DRY_RUN,
                parsed.restaurants().size(),
                parsed.dishes().size(),
                restaurantsInserted,
                restaurantsUpdated,
                0,
                dishesInserted,
                dishesUpdated,
                0,
                allergenLinksProcessed,
                Duration.between(startedAt, Instant.now()));
    }

    private Restaurant toRestaurant(RestaurantImportRow row, Restaurant existing, Instant now) {
        Instant createdAt = existing == null ? now : existing.getCreatedAt();
        Instant sourceUpdatedAt = existing == null ? null : existing.getSourceUpdatedAt();
        return new Restaurant(
                row.id(),
                row.name(),
                row.city(),
                row.cuisine(),
                row.description(),
                row.lat(),
                row.lng(),
                row.rating(),
                row.openHours(),
                row.openTime(),
                row.closeTime(),
                row.closesNextDay(),
                row.isOpen(),
                row.priceBand(),
                sourceUpdatedAt,
                createdAt,
                now);
    }

    private Dish toDish(DishImportRow row, Restaurant restaurant, Dish existing, Instant now) {
        Instant createdAt = existing == null ? now : existing.getCreatedAt();
        Instant sourceUpdatedAt = existing == null ? null : existing.getSourceUpdatedAt();
        boolean available = existing == null || existing.isAvailable();
        Dish dish = new Dish(
                row.id(),
                restaurant,
                row.name(),
                row.vegType(),
                row.jainFriendly(),
                row.spiceLevel(),
                row.price(),
                row.prepMinutes(),
                row.rating(),
                available,
                sourceUpdatedAt,
                createdAt,
                now);
        row.allergens().forEach(dish::addAllergen);
        return dish;
    }

    private void persistFailureAudit(DatasetImportRun started, RuntimeException failure) {
        try {
            auditService.finish(started, DatasetImportRunStatus.FAILED, 0, 0, 0, errorMessage(failure));
        } catch (RuntimeException auditFailure) {
            log.error("Unable to persist FAILED audit record for dataset import {}", started.getId(),
                    auditFailure);
            failure.addSuppressed(auditFailure);
        }
    }

    private String errorMessage(RuntimeException failure) {
        String message = failure.getMessage();
        String value = message == null || message.isBlank()
                ? failure.getClass().getSimpleName()
                : message;
        return value.length() <= MAX_ERROR_MESSAGE_LENGTH
                ? value
                : value.substring(0, MAX_ERROR_MESSAGE_LENGTH);
    }

    private String datasetName(Path datasetDirectory) {
        Path fileName = datasetDirectory.toAbsolutePath().normalize().getFileName();
        String name = fileName == null ? "dataset" : fileName.toString();
        if (name.length() > MAX_DATASET_NAME_LENGTH) {
            throw new DatasetImportException("Dataset name exceeds "
                    + MAX_DATASET_NAME_LENGTH + " characters: " + name);
        }
        return name;
    }
}
