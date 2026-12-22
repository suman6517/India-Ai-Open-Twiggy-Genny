package com.twiggy.genie.dataset;

import com.twiggy.genie.enums.DatasetImportMode;
import java.time.Duration;
import java.util.UUID;

/**
 * Result of one dataset import execution.
 *
 * <p>The current audit table can store aggregate processed counts only, so the
 * per-outcome counters are reported here and in the application log.
 */
public record DatasetImportSummary(
        UUID importRunId,
        DatasetImportMode mode,
        int restaurantRows,
        int dishRows,
        int restaurantsInserted,
        int restaurantsUpdated,
        int restaurantsSkipped,
        int dishesInserted,
        int dishesUpdated,
        int dishesSkipped,
        int allergenLinksProcessed,
        Duration duration) {

    public int totalRows() {
        return restaurantRows + dishRows;
    }
}
