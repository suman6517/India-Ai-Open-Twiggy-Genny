-- V10: Razorpay sandbox payments and checkout fulfillment snapshots.

ALTER TABLE checkout_groups
    ADD COLUMN delivery_address_id UUID NULL,
    ADD COLUMN delivery_label_snapshot VARCHAR(30) NULL,
    ADD COLUMN delivery_line1_snapshot VARCHAR(200) NULL,
    ADD COLUMN delivery_line2_snapshot VARCHAR(200) NULL,
    ADD COLUMN delivery_city_snapshot VARCHAR(50) NULL,
    ADD COLUMN delivery_state_snapshot VARCHAR(50) NULL,
    ADD COLUMN delivery_postal_code_snapshot VARCHAR(10) NULL,
    ADD COLUMN delivery_lat_snapshot NUMERIC(9,6) NULL,
    ADD COLUMN delivery_lng_snapshot NUMERIC(9,6) NULL,
    ADD COLUMN delivery_contact_phone_snapshot VARCHAR(20) NULL,
    ADD COLUMN delivery_fee_per_restaurant NUMERIC(10,2) NULL,
    ADD COLUMN tax_rate NUMERIC(5,4) NULL,
    ADD COLUMN orders_created_at TIMESTAMPTZ NULL;

ALTER TABLE checkout_groups
    ADD CONSTRAINT fk_checkout_groups_delivery_address_id__delivery_addresses_id
        FOREIGN KEY (delivery_address_id) REFERENCES delivery_addresses (id) ON DELETE SET NULL;

CREATE INDEX ix_checkout_groups_delivery_address_id
    ON checkout_groups (delivery_address_id);

-- Existing checkout groups already produced their orders. Copy one address
-- snapshot from their first child order and mark fulfillment complete.
UPDATE checkout_groups g
SET delivery_address_id = src.delivery_address_id,
    delivery_label_snapshot = src.delivery_label_snapshot,
    delivery_line1_snapshot = src.delivery_line1_snapshot,
    delivery_line2_snapshot = src.delivery_line2_snapshot,
    delivery_city_snapshot = src.delivery_city_snapshot,
    delivery_state_snapshot = src.delivery_state_snapshot,
    delivery_postal_code_snapshot = src.delivery_postal_code_snapshot,
    delivery_lat_snapshot = src.delivery_lat_snapshot,
    delivery_lng_snapshot = src.delivery_lng_snapshot,
    delivery_contact_phone_snapshot = src.delivery_contact_phone_snapshot
FROM (
    SELECT DISTINCT ON (checkout_group_id)
        checkout_group_id,
        delivery_address_id,
        delivery_label_snapshot,
        delivery_line1_snapshot,
        delivery_line2_snapshot,
        delivery_city_snapshot,
        delivery_state_snapshot,
        delivery_postal_code_snapshot,
        delivery_lat_snapshot,
        delivery_lng_snapshot,
        delivery_contact_phone_snapshot
    FROM customer_orders
    ORDER BY checkout_group_id, created_at ASC, id ASC
) src
WHERE g.id = src.checkout_group_id;

UPDATE checkout_groups g
SET orders_created_at = g.created_at
WHERE EXISTS (
    SELECT 1 FROM customer_orders o WHERE o.checkout_group_id = g.id
);

CREATE TABLE checkout_group_items (
    id                     UUID          NOT NULL,
    checkout_group_id      UUID          NOT NULL,
    restaurant_id          VARCHAR(10)   NOT NULL,
    dish_id                VARCHAR(10)   NOT NULL,
    dish_name_snapshot     VARCHAR(150)  NOT NULL,
    veg_type_snapshot      VARCHAR(10)   NOT NULL,
    jain_friendly_snapshot BOOLEAN       NOT NULL,
    spice_level_snapshot   SMALLINT      NOT NULL,
    unit_price             NUMERIC(10,2) NOT NULL,
    quantity               INTEGER       NOT NULL,
    line_total             NUMERIC(10,2) NOT NULL,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_checkout_group_items PRIMARY KEY (id),
    CONSTRAINT fk_checkout_group_items_group_id__checkout_groups_id
        FOREIGN KEY (checkout_group_id) REFERENCES checkout_groups (id) ON DELETE CASCADE,
    CONSTRAINT fk_checkout_group_items_restaurant_id__restaurants_id
        FOREIGN KEY (restaurant_id) REFERENCES restaurants (id) ON DELETE RESTRICT,
    CONSTRAINT fk_checkout_group_items_dish_id__dishes_id
        FOREIGN KEY (dish_id) REFERENCES dishes (id) ON DELETE RESTRICT,
    CONSTRAINT uk_checkout_group_items_group_dish UNIQUE (checkout_group_id, dish_id),
    CONSTRAINT ck_checkout_group_items_veg_type
        CHECK (veg_type_snapshot IN ('veg', 'nonveg', 'egg')),
    CONSTRAINT ck_checkout_group_items_spice_level
        CHECK (spice_level_snapshot BETWEEN 0 AND 5),
    CONSTRAINT ck_checkout_group_items_unit_price CHECK (unit_price >= 0),
    CONSTRAINT ck_checkout_group_items_quantity CHECK (quantity > 0),
    CONSTRAINT ck_checkout_group_items_line_total CHECK (line_total >= 0)
);

CREATE INDEX ix_checkout_group_items_group_id
    ON checkout_group_items (checkout_group_id);
CREATE INDEX ix_checkout_group_items_dish_id
    ON checkout_group_items (dish_id);
CREATE INDEX ix_checkout_group_items_restaurant_id
    ON checkout_group_items (restaurant_id);

CREATE TABLE checkout_group_item_allergens (
    checkout_group_item_id UUID        NOT NULL,
    allergen               VARCHAR(30) NOT NULL,
    CONSTRAINT pk_checkout_group_item_allergens
        PRIMARY KEY (checkout_group_item_id, allergen),
    CONSTRAINT fk_checkout_group_item_allergens_item_id__checkout_group_items_id
        FOREIGN KEY (checkout_group_item_id) REFERENCES checkout_group_items (id) ON DELETE CASCADE,
    CONSTRAINT ck_checkout_group_item_allergens_allergen
        CHECK (allergen IN ('dairy', 'gluten', 'soy', 'peanut', 'tree_nut', 'egg', 'shellfish'))
);

CREATE TABLE payment_attempts (
    id                     UUID          NOT NULL,
    checkout_group_id      UUID          NOT NULL,
    user_id                UUID          NOT NULL,
    razorpay_order_id      VARCHAR(100)  NULL,
    razorpay_payment_id    VARCHAR(100)  NULL,
    amount                 BIGINT        NOT NULL,
    currency               CHAR(3)       NOT NULL,
    status                 VARCHAR(20)   NOT NULL,
    failure_reason         VARCHAR(255)  NULL,
    verified_at            TIMESTAMPTZ   NULL,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_payment_attempts PRIMARY KEY (id),
    CONSTRAINT fk_payment_attempts_checkout_group_id__checkout_groups_id
        FOREIGN KEY (checkout_group_id) REFERENCES checkout_groups (id) ON DELETE RESTRICT,
    CONSTRAINT fk_payment_attempts_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_payment_attempts_amount CHECK (amount > 0),
    CONSTRAINT ck_payment_attempts_status
        CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'REFUNDED'))
);

CREATE INDEX ix_payment_attempts_checkout_group_id
    ON payment_attempts (checkout_group_id);
CREATE INDEX ix_payment_attempts_user_id
    ON payment_attempts (user_id);
CREATE UNIQUE INDEX uk_payment_attempts_razorpay_order_id
    ON payment_attempts (razorpay_order_id)
    WHERE razorpay_order_id IS NOT NULL;
CREATE UNIQUE INDEX uk_payment_attempts_razorpay_payment_id
    ON payment_attempts (razorpay_payment_id)
    WHERE razorpay_payment_id IS NOT NULL;
CREATE UNIQUE INDEX uk_payment_attempts_checkout_active
    ON payment_attempts (checkout_group_id)
    WHERE status IN ('PENDING', 'PAID');

CREATE TABLE payment_webhook_events (
    event_id     VARCHAR(100) NOT NULL,
    event_type   VARCHAR(80)  NOT NULL,
    received_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    processed_at TIMESTAMPTZ  NULL,
    CONSTRAINT pk_payment_webhook_events PRIMARY KEY (event_id)
);
