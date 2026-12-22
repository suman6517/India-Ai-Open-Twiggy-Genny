package com.twiggy.genie.dataset;

import com.twiggy.genie.enums.DatasetImportMode;
import java.nio.file.Path;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Explicit command-line entry point for dataset importing.
 *
 * <p>The runner is only registered when
 * {@code twiggy.dataset.import.enabled=true}; normal application startup never
 * imports data.
 */
@Component
@ConditionalOnProperty(prefix = "twiggy.dataset.import", name = "enabled", havingValue = "true")
@Slf4j
public class DatasetImportRunner implements ApplicationRunner {

    private final DatasetImportService datasetImportService;
    private final Path datasetPath;
    private final String modeValue;

    public DatasetImportRunner(DatasetImportService datasetImportService,
                               @Value("${twiggy.dataset.import.path:data/twiggy_genie_v1}")
                               String datasetPath,
                               @Value("${twiggy.dataset.import.mode:INSERT}")
                               String modeValue) {
        this.datasetImportService = datasetImportService;
        this.datasetPath = Path.of(datasetPath);
        this.modeValue = modeValue;
    }

    @Override
    public void run(ApplicationArguments args) {
        DatasetImportMode mode = resolveMode(modeValue);
        log.info("Starting explicit dataset import from {} in {} mode", datasetPath, mode);
        DatasetImportSummary summary = datasetImportService.importDataset(datasetPath, mode);
        log.info("Dataset import summary: mode={}, totalRows={}, restaurants[inserted={}, updated={}, "
                        + "skipped={}], dishes[inserted={}, updated={}, skipped={}], allergenLinks={}, duration={}",
                summary.mode(), summary.totalRows(),
                summary.restaurantsInserted(), summary.restaurantsUpdated(), summary.restaurantsSkipped(),
                summary.dishesInserted(), summary.dishesUpdated(), summary.dishesSkipped(),
                summary.allergenLinksProcessed(), summary.duration());
    }

    static DatasetImportMode resolveMode(String value) {
        String normalized = value == null ? "INSERT" : value.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "INSERT", "INITIAL", "BOOTSTRAP_INSERT_ONLY" ->
                    DatasetImportMode.BOOTSTRAP_INSERT_ONLY;
            case "UPSERT", "SYNC", "EXPLICIT_SOURCE_SYNC" ->
                    DatasetImportMode.EXPLICIT_SOURCE_SYNC;
            case "DRY_RUN", "DRYRUN" -> DatasetImportMode.DRY_RUN;
            default -> throw new IllegalArgumentException("Unsupported import mode '" + value
                    + "'. Use INSERT, UPSERT or DRY_RUN.");
        };
    }
}
