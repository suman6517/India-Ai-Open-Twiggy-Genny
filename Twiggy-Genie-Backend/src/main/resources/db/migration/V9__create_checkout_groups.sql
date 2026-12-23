-- V9: One checkout group can own multiple restaurant orders.

CREATE TABLE checkout_groups (
    id              UUID          NOT NULL,
    user_id         UUID          NOT NULL,
    cart_id         UUID          NULL,
    cart_version    BIGINT        NOT NULL,
    item_total      NUMERIC(10,2) NOT NULL,
    delivery_fee    NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    taxes           NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    grand_total     NUMERIC(10,2) NOT NULL,
    currency        CHAR(3)       NOT NULL DEFAULT 'INR',
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_checkout_groups PRIMARY KEY (id),
    CONSTRAINT fk_checkout_groups_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_checkout_groups_cart_id__carts_id
        FOREIGN KEY (cart_id) REFERENCES carts (id) ON DELETE SET NULL,
    CONSTRAINT ck_checkout_groups_cart_version CHECK (cart_version >= 0),
    CONSTRAINT ck_checkout_groups_item_total CHECK (item_total >= 0),
    CONSTRAINT ck_checkout_groups_delivery_fee CHECK (delivery_fee >= 0),
    CONSTRAINT ck_checkout_groups_taxes CHECK (taxes >= 0),
    CONSTRAINT ck_checkout_groups_grand_total CHECK (grand_total >= 0)
);

CREATE UNIQUE INDEX uk_checkout_groups_cart_id
    ON checkout_groups (cart_id)
    WHERE cart_id IS NOT NULL;

CREATE INDEX ix_checkout_groups_user_id_created_at
    ON checkout_groups (user_id, created_at DESC);

ALTER TABLE customer_orders
    ADD COLUMN checkout_group_id UUID NULL;

-- Existing orders become one-order checkout groups. Their per-order
-- confirmation data stays on customer_orders; new checkouts use the same
-- columns for internal, per-restaurant values.
INSERT INTO checkout_groups (
    id, user_id, cart_id, cart_version, item_total, delivery_fee, taxes,
    grand_total, currency, created_at, updated_at)
SELECT
    id, user_id, NULL, cart_version, item_total, delivery_fee, taxes,
    grand_total, currency, created_at, updated_at
FROM customer_orders;

UPDATE customer_orders
SET checkout_group_id = id;

ALTER TABLE customer_orders
    ALTER COLUMN checkout_group_id SET NOT NULL;

ALTER TABLE customer_orders
    ADD CONSTRAINT fk_customer_orders_checkout_group_id__checkout_groups_id
        FOREIGN KEY (checkout_group_id) REFERENCES checkout_groups (id) ON DELETE RESTRICT;

CREATE INDEX ix_customer_orders_checkout_group_id
    ON customer_orders (checkout_group_id);

CREATE UNIQUE INDEX uk_customer_orders_checkout_group_restaurant
    ON customer_orders (checkout_group_id, restaurant_id);
