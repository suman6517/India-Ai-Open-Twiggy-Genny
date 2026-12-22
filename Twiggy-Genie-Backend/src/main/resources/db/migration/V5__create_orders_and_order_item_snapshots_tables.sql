-- V5: Orders and order item snapshot tables

CREATE TABLE customer_orders (
    id                              UUID          NOT NULL,
    user_id                         UUID          NOT NULL,
    restaurant_id                   VARCHAR(10)   NOT NULL,
    restaurant_name_snapshot        VARCHAR(120)  NOT NULL,
    restaurant_city_snapshot        VARCHAR(50)   NOT NULL,
    restaurant_cuisine_snapshot      VARCHAR(50)   NOT NULL,
    restaurant_lat_snapshot         NUMERIC(9,6)  NOT NULL,
    restaurant_lng_snapshot         NUMERIC(9,6)  NOT NULL,
    delivery_address_id             UUID          NULL,
    delivery_label_snapshot         VARCHAR(30)   NULL,
    delivery_line1_snapshot         VARCHAR(200)  NOT NULL,
    delivery_line2_snapshot         VARCHAR(200)  NULL,
    delivery_city_snapshot          VARCHAR(50)   NOT NULL,
    delivery_state_snapshot         VARCHAR(50)   NULL,
    delivery_postal_code_snapshot   VARCHAR(10)   NULL,
    delivery_lat_snapshot           NUMERIC(9,6)  NULL,
    delivery_lng_snapshot           NUMERIC(9,6)  NULL,
    delivery_contact_phone_snapshot VARCHAR(20)   NULL,
    status                          VARCHAR(30)   NOT NULL DEFAULT 'PLACED',
    payment_status                  VARCHAR(20)   NOT NULL DEFAULT 'NOT_REQUIRED',
    item_total                      NUMERIC(10,2) NOT NULL,
    delivery_fee                    NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    taxes                           NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    discount_total                  NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    grand_total                     NUMERIC(10,2) NOT NULL,
    currency                        CHAR(3)       NOT NULL DEFAULT 'INR',
    special_instructions            TEXT          NULL,
    confirmation_id                 UUID          NOT NULL,
    confirmation_expires_at         TIMESTAMPTZ   NOT NULL,
    confirmation_used_at            TIMESTAMPTZ   NULL,
    cart_version                    BIGINT        NOT NULL,
    placed_at                       TIMESTAMPTZ   NULL,
    cancelled_at                    TIMESTAMPTZ   NULL,
    cancel_reason                   VARCHAR(255)  NULL,
    created_at                      TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at                      TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_customer_orders PRIMARY KEY (id),
    CONSTRAINT fk_customer_orders_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_customer_orders_restaurant_id__restaurants_id
        FOREIGN KEY (restaurant_id) REFERENCES restaurants (id) ON DELETE RESTRICT,
    CONSTRAINT fk_customer_orders_delivery_address_id__delivery_addresses_id
        FOREIGN KEY (delivery_address_id) REFERENCES delivery_addresses (id) ON DELETE SET NULL,
    CONSTRAINT uk_customer_orders_confirmation_id UNIQUE (confirmation_id),
    CONSTRAINT ck_customer_orders_status
        CHECK (status IN ('PLACED', 'ACCEPTED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED')),
    CONSTRAINT ck_customer_orders_payment_status
        CHECK (payment_status IN ('NOT_REQUIRED', 'PENDING', 'PAID', 'FAILED', 'REFUNDED')),
    CONSTRAINT ck_customer_orders_item_total CHECK (item_total >= 0),
    CONSTRAINT ck_customer_orders_delivery_fee CHECK (delivery_fee >= 0),
    CONSTRAINT ck_customer_orders_taxes CHECK (taxes >= 0),
    CONSTRAINT ck_customer_orders_discount_total CHECK (discount_total >= 0),
    CONSTRAINT ck_customer_orders_grand_total CHECK (grand_total >= 0),
    CONSTRAINT ck_customer_orders_cart_version CHECK (cart_version >= 0)
);

CREATE INDEX ix_customer_orders_user_id_created_at
    ON customer_orders (user_id, created_at DESC);

CREATE INDEX ix_customer_orders_restaurant_id_status
    ON customer_orders (restaurant_id, status);

CREATE INDEX ix_customer_orders_status_created_at
    ON customer_orders (status, created_at);

CREATE TABLE order_items (
    id                    UUID          NOT NULL,
    order_id              UUID          NOT NULL,
    dish_id               VARCHAR(10)   NOT NULL,
    dish_name_snapshot    VARCHAR(150)  NOT NULL,
    veg_type_snapshot     VARCHAR(10)   NOT NULL,
    jain_friendly_snapshot BOOLEAN      NOT NULL,
    spice_level_snapshot  SMALLINT      NOT NULL,
    unit_price            NUMERIC(10,2) NOT NULL,
    quantity              INTEGER       NOT NULL,
    line_total            NUMERIC(10,2) NOT NULL,
    CONSTRAINT pk_order_items PRIMARY KEY (id),
    CONSTRAINT fk_order_items_order_id__customer_orders_id
        FOREIGN KEY (order_id) REFERENCES customer_orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_order_items_dish_id__dishes_id
        FOREIGN KEY (dish_id) REFERENCES dishes (id) ON DELETE RESTRICT,
    CONSTRAINT ck_order_items_veg_type_snapshot CHECK (veg_type_snapshot IN ('veg', 'nonveg', 'egg')),
    CONSTRAINT ck_order_items_spice_level_snapshot CHECK (spice_level_snapshot BETWEEN 0 AND 5),
    CONSTRAINT ck_order_items_unit_price CHECK (unit_price >= 0),
    CONSTRAINT ck_order_items_quantity CHECK (quantity > 0),
    CONSTRAINT ck_order_items_line_total CHECK (line_total >= 0)
);

CREATE INDEX ix_order_items_order_id ON order_items (order_id);
CREATE INDEX ix_order_items_dish_id ON order_items (dish_id);

CREATE TABLE order_item_allergens (
    order_item_id UUID        NOT NULL,
    allergen      VARCHAR(30) NOT NULL,
    CONSTRAINT pk_order_item_allergens PRIMARY KEY (order_item_id, allergen),
    CONSTRAINT fk_order_item_allergens_order_item_id__order_items_id
        FOREIGN KEY (order_item_id) REFERENCES order_items (id) ON DELETE CASCADE,
    CONSTRAINT ck_order_item_allergens_allergen
        CHECK (allergen IN ('dairy', 'gluten', 'soy', 'peanut', 'tree_nut', 'egg', 'shellfish'))
);
