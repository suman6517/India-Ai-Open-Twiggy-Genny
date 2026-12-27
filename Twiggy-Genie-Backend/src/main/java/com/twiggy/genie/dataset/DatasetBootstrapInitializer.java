package com.twiggy.genie.dataset;

import com.twiggy.genie.enums.DatasetImportMode;
import java.nio.file.Path;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Optional startup dataset bootstrap for fresh environments (e.g. Render).
 *
 * <p>Runs only when DB_INIT_ON_STARTUP=true. Uses idempotent INSERT-only mode
 * so existing rows are preserved/skipped and restarts do not duplicate data.
 * Flyway must complete before this runner executes.
 */
@Component
@ConditionalOnProperty(name = "DB_INIT_ON_STARTUP", havingValue = "true")
@Order(0)
@Slf4j
public class DatasetBootstrapInitializer implements ApplicationRunner {

    private final DatasetImportService datasetImportService;
    private final Path datasetPath;
    private final boolean explicitRunnerEnabled;

    public DatasetBootstrapInitializer(
            DatasetImportService datasetImportService,
            Flyway flyway,
            @Value("${twiggy.dataset.import.path:data/twiggy_genie_v1}") String datasetPath,
            @Value("${twiggy.dataset.import.enabled:false}") boolean explicitRunnerEnabled) {
        // Flyway is injected to ensure migrations are initialized before bootstrap.
        this.datasetImportService = datasetImportService;
        this.datasetPath = Path.of(datasetPath);
        this.explicitRunnerEnabled = explicitRunnerEnabled;
        log.debug("Dataset bootstrap initializer ready (flyway={})", flyway.getClass().getName());
    }

    @Override
    public void run(ApplicationArguments args) {
        if (explicitRunnerEnabled) {
            log.info("DB_INIT_ON_STARTUP is true but twiggy.dataset.import.enabled is also true; skipping bootstrap initializer to avoid duplicate import run.");
            return;
        }
        log.info("DB_INIT_ON_STARTUP=true: bootstrapping dataset from {} (INSERT-only, idempotent)", datasetPath.toAbsolutePath());
        DatasetImportSummary summary = datasetImportService.importDataset(datasetPath, DatasetImportMode.BOOTSTRAP_INSERT_ONLY);
        log.info("Dataset bootstrap completed: restaurants(inserted={}, skipped={}), dishes(inserted={}, skipped={}), allergens={}",
                summary.restaurantsInserted(), summary.restaurantsSkipped(),
                summary.dishesInserted(), summary.dishesSkipped(),
                summary.allergenLinksProcessed());
    }
}
