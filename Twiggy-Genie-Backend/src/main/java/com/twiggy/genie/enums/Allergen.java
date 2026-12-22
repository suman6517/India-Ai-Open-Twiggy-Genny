package com.twiggy.genie.enums;

import java.util.Arrays;

public enum Allergen {
    DAIRY("dairy"),
    GLUTEN("gluten"),
    SOY("soy"),
    PEANUT("peanut"),
    TREE_NUT("tree_nut"),
    EGG("egg"),
    SHELLFISH("shellfish");

    private final String dbValue;

    Allergen(String dbValue) {
        this.dbValue = dbValue;
    }

    public String getDbValue() {
        return dbValue;
    }

    public static Allergen fromDbValue(String dbValue) {
        return Arrays.stream(values())
                .filter(value -> value.dbValue.equals(dbValue))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown allergen db value: " + dbValue));
    }
}
