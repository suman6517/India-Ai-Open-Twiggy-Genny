package com.twiggy.genie.dataset;

import com.twiggy.genie.entity.DatasetImportRun;
import com.twiggy.genie.enums.DatasetImportRunStatus;
import com.twiggy.genie.repository.DatasetImportRunRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists import audit rows in independent transactions.
 *
 * <p>{@code REQUIRES_NEW} is essential: a FAILED audit record must survive the
 * rollback of the dataset import transaction.
 */
@Service
@RequiredArgsConstructor
public class DatasetImportAuditService {

    private final DatasetImportRunRepository datasetImportRunRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void start(DatasetImportRun run) {
        datasetImportRunRepository.saveAndFlush(run);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void finish(DatasetImportRun started,
                       DatasetImportRunStatus status,
                       int restaurantsProcessed,
                       int dishesProcessed,
                       int allergensProcessed,
                       String errorMessage) {
        DatasetImportRun finished = new DatasetImportRun(
                started.getId(),
                started.getDatasetName(),
                started.getDatasetVersion(),
                started.getSourceFormat(),
                started.getChecksumSha256(),
                started.getMode(),
                status,
                restaurantsProcessed,
                dishesProcessed,
                allergensProcessed,
                started.getStartedAt(),
                Instant.now(),
                errorMessage);
        datasetImportRunRepository.saveAndFlush(finished);
    }
}
