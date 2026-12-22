package com.twiggy.genie.entity;

import java.time.Instant;
import java.util.UUID;

final class EntityLifecycleValidator {

    private EntityLifecycleValidator() {
    }

    static void requireUuidId(UUID id, String entityName) {
        requireAssignedId(id, entityName);
    }

    static void requireAssignedId(Object id, String entityName) {
        if (id == null || (id instanceof String stringId && stringId.isBlank())) {
            throw new IllegalStateException(entityName + " requires an application-assigned identifier before persistence");
        }
    }

    static void requireTimestamps(Instant createdAt, Instant updatedAt, String entityName) {
        requireNonNull(createdAt, entityName, "createdAt");
        requireNonNull(updatedAt, entityName, "updatedAt");
    }

    static void requireNonNull(Object value, String entityName, String fieldName) {
        if (value == null) {
            throw new IllegalStateException(entityName + " requires " + fieldName + " before persistence");
        }
    }
}
