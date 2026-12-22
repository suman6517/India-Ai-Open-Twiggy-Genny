package com.twiggy.genie.repository;

import com.twiggy.genie.entity.DatasetImportRun;
import com.twiggy.genie.enums.DatasetImportRunStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DatasetImportRunRepository extends JpaRepository<DatasetImportRun, UUID> {

    Page<DatasetImportRun> findByDatasetName(String datasetName, Pageable pageable);

    Optional<DatasetImportRun> findFirstByDatasetNameOrderByStartedAtDesc(String datasetName);

    List<DatasetImportRun> findByStatus(DatasetImportRunStatus status);
}
