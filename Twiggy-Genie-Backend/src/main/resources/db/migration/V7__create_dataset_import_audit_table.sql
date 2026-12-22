-- V7: Dataset import audit table (supports safe/repeatable dataset import reporting)

CREATE TABLE dataset_import_runs (
    id                  UUID          NOT NULL,
    dataset_name        VARCHAR(100)  NOT NULL,
    dataset_version     VARCHAR(50)   NOT NULL,
    source_format       VARCHAR(10)   NOT NULL,
    checksum_sha256     VARCHAR(64)   NOT NULL,
    mode                VARCHAR(30)   NOT NULL,
    status              VARCHAR(20)   NOT NULL,
    restaurants_processed INTEGER     NOT NULL DEFAULT 0,
    dishes_processed      INTEGER     NOT NULL DEFAULT 0,
    allergens_processed   INTEGER     NOT NULL DEFAULT 0,
    started_at          TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    completed_at        TIMESTAMPTZ   NULL,
    error_message       TEXT          NULL,
    CONSTRAINT pk_dataset_import_runs PRIMARY KEY (id),
    CONSTRAINT ck_dataset_import_runs_source_format CHECK (source_format IN ('JSON', 'CSV')),
    CONSTRAINT ck_dataset_import_runs_mode
        CHECK (mode IN ('BOOTSTRAP_INSERT_ONLY', 'EXPLICIT_SOURCE_SYNC', 'DRY_RUN')),
    CONSTRAINT ck_dataset_import_runs_status CHECK (status IN ('STARTED', 'SUCCESS', 'FAILED')),
    CONSTRAINT ck_dataset_import_runs_restaurants_processed CHECK (restaurants_processed >= 0),
    CONSTRAINT ck_dataset_import_runs_dishes_processed CHECK (dishes_processed >= 0),
    CONSTRAINT ck_dataset_import_runs_allergens_processed CHECK (allergens_processed >= 0)
);

CREATE INDEX ix_dataset_import_runs_dataset_name_started_at
    ON dataset_import_runs (dataset_name, started_at DESC);

CREATE INDEX ix_dataset_import_runs_checksum_sha256
    ON dataset_import_runs (checksum_sha256);
