package com.twiggy.genie.entity;

import com.twiggy.genie.enums.DatasetImportMode;
import com.twiggy.genie.enums.DatasetImportRunStatus;
import com.twiggy.genie.enums.DatasetSourceFormat;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "dataset_import_runs")
public class DatasetImportRun {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "dataset_name", nullable = false, length = 100)
    private String datasetName;

    @Column(name = "dataset_version", nullable = false, length = 50)
    private String datasetVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_format", nullable = false, length = 10)
    private DatasetSourceFormat sourceFormat;

    @Column(name = "checksum_sha256", nullable = false, length = 64)
    private String checksumSha256;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 30)
    private DatasetImportMode mode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private DatasetImportRunStatus status;

    @Column(name = "restaurants_processed", nullable = false)
    private int restaurantsProcessed;

    @Column(name = "dishes_processed", nullable = false)
    private int dishesProcessed;

    @Column(name = "allergens_processed", nullable = false)
    private int allergensProcessed;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    public DatasetImportRun(UUID id,
                            String datasetName,
                            String datasetVersion,
                            DatasetSourceFormat sourceFormat,
                            String checksumSha256,
                            DatasetImportMode mode,
                            DatasetImportRunStatus status,
                            int restaurantsProcessed,
                            int dishesProcessed,
                            int allergensProcessed,
                            Instant startedAt,
                            Instant completedAt,
                            String errorMessage) {
        this.id = id;
        this.datasetName = datasetName;
        this.datasetVersion = datasetVersion;
        this.sourceFormat = sourceFormat;
        this.checksumSha256 = checksumSha256;
        this.mode = mode;
        this.status = status;
        this.restaurantsProcessed = restaurantsProcessed;
        this.dishesProcessed = dishesProcessed;
        this.allergensProcessed = allergensProcessed;
        this.startedAt = startedAt;
        this.completedAt = completedAt;
        this.errorMessage = errorMessage;
    }

    @PrePersist
    private void validateBeforePersist() {
        EntityLifecycleValidator.requireUuidId(id, "DatasetImportRun");
        EntityLifecycleValidator.requireNonNull(datasetName, "DatasetImportRun", "datasetName");
        EntityLifecycleValidator.requireNonNull(datasetVersion, "DatasetImportRun", "datasetVersion");
        EntityLifecycleValidator.requireNonNull(sourceFormat, "DatasetImportRun", "sourceFormat");
        EntityLifecycleValidator.requireNonNull(checksumSha256, "DatasetImportRun", "checksumSha256");
        EntityLifecycleValidator.requireNonNull(mode, "DatasetImportRun", "mode");
        EntityLifecycleValidator.requireNonNull(status, "DatasetImportRun", "status");
        EntityLifecycleValidator.requireNonNull(startedAt, "DatasetImportRun", "startedAt");
    }
}
