-- V3: Dishes and dish allergens tables

CREATE TABLE dishes (
    id                VARCHAR(10)   NOT NULL,
    restaurant_id     VARCHAR(10)   NOT NULL,
    name              VARCHAR(150)  NOT NULL,
    veg_type          VARCHAR(10)   NOT NULL,
    jain_friendly     BOOLEAN       NOT NULL,
    spice_level       SMALLINT      NOT NULL,
    price             NUMERIC(10,2) NOT NULL,
    prep_minutes      SMALLINT      NOT NULL,
    rating            NUMERIC(2,1)  NOT NULL,
    is_available      BOOLEAN       NOT NULL DEFAULT TRUE,
    source_updated_at TIMESTAMPTZ   NULL,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_dishes PRIMARY KEY (id),
    CONSTRAINT fk_dishes_restaurant_id__restaurants_id
        FOREIGN KEY (restaurant_id) REFERENCES restaurants (id) ON DELETE RESTRICT,
    CONSTRAINT ck_dishes_veg_type CHECK (veg_type IN ('veg', 'nonveg', 'egg')),
    CONSTRAINT ck_dishes_spice_level CHECK (spice_level BETWEEN 0 AND 5),
    CONSTRAINT ck_dishes_price CHECK (price >= 0),
    CONSTRAINT ck_dishes_prep_minutes CHECK (prep_minutes > 0),
    CONSTRAINT ck_dishes_rating CHECK (rating >= 0 AND rating <= 5)
);

CREATE INDEX ix_dishes_restaurant_id ON dishes (restaurant_id);
CREATE INDEX ix_dishes_restaurant_id_is_available ON dishes (restaurant_id, is_available);
CREATE INDEX ix_dishes_veg_type ON dishes (veg_type);
CREATE INDEX ix_dishes_jain_friendly ON dishes (jain_friendly);
CREATE INDEX ix_dishes_price ON dishes (price);
CREATE INDEX ix_dishes_prep_minutes ON dishes (prep_minutes);
CREATE INDEX ix_dishes_rating ON dishes (rating);

CREATE TABLE dish_allergens (
    dish_id  VARCHAR(10) NOT NULL,
    allergen VARCHAR(30) NOT NULL,
    CONSTRAINT pk_dish_allergens PRIMARY KEY (dish_id, allergen),
    CONSTRAINT fk_dish_allergens_dish_id__dishes_id
        FOREIGN KEY (dish_id) REFERENCES dishes (id) ON DELETE CASCADE,
    CONSTRAINT ck_dish_allergens_allergen
        CHECK (allergen IN ('dairy', 'gluten', 'soy', 'peanut', 'tree_nut', 'egg', 'shellfish'))
);

CREATE INDEX ix_dish_allergens_allergen ON dish_allergens (allergen);
