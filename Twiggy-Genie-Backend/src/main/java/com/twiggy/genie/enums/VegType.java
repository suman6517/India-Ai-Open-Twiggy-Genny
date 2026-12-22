package com.twiggy.genie.enums;

import java.util.Arrays;

public enum VegType {
    VEG("veg"),
    NONVEG("nonveg"),
    EGG("egg");

    private final String dbValue;

    VegType(String dbValue) {
        this.dbValue = dbValue;
    }

    public String getDbValue() {
        return dbValue;
    }

    public static VegType fromDbValue(String dbValue) {
        return Arrays.stream(values())
                .filter(value -> value.dbValue.equals(dbValue))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown veg type db value: " + dbValue));
    }
}
