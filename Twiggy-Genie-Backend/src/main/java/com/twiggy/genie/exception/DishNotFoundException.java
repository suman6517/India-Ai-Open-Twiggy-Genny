package com.twiggy.genie.exception;

public class DishNotFoundException extends RuntimeException {

    public DishNotFoundException() {
        super("Dish not found");
    }
}
