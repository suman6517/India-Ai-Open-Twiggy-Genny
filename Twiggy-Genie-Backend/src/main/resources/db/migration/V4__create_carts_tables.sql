-- V4: Carts and cart items tables

CREATE TABLE carts (
    id            UUID        NOT NULL,
    user_id       UUID        NOT NULL,
    restaurant_id VARCHAR(10) NULL,
    status        VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    version       BIGINT      NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_carts PRIMARY KEY (id),
    CONSTRAINT fk_carts_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_carts_restaurant_id__restaurants_id
        FOREIGN KEY (restaurant_id) REFERENCES restaurants (id) ON DELETE RESTRICT,
    CONSTRAINT ck_carts_status CHECK (status IN ('ACTIVE', 'CHECKED_OUT', 'ABANDONED')),
    CONSTRAINT ck_carts_version CHECK (version >= 0)
);

CREATE INDEX ix_carts_user_id_status ON carts (user_id, status);

CREATE UNIQUE INDEX uk_carts_user_id_active
    ON carts (user_id)
    WHERE status = 'ACTIVE';

CREATE TABLE cart_items (
    id                  UUID          NOT NULL,
    cart_id             UUID          NOT NULL,
    dish_id             VARCHAR(10)   NOT NULL,
    quantity            INTEGER       NOT NULL,
    unit_price_snapshot NUMERIC(10,2) NOT NULL,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_cart_items PRIMARY KEY (id),
    CONSTRAINT fk_cart_items_cart_id__carts_id
        FOREIGN KEY (cart_id) REFERENCES carts (id) ON DELETE CASCADE,
    CONSTRAINT fk_cart_items_dish_id__dishes_id
        FOREIGN KEY (dish_id) REFERENCES dishes (id) ON DELETE RESTRICT,
    CONSTRAINT uk_cart_items_cart_id_dish_id UNIQUE (cart_id, dish_id),
    CONSTRAINT ck_cart_items_quantity CHECK (quantity > 0),
    CONSTRAINT ck_cart_items_unit_price_snapshot CHECK (unit_price_snapshot >= 0)
);

CREATE INDEX ix_cart_items_cart_id ON cart_items (cart_id);
CREATE INDEX ix_cart_items_dish_id ON cart_items (dish_id);
