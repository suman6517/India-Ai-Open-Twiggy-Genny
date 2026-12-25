-- V16: Payment-free checkout confirmations (preview -> place_order).
-- Stores only a hash of the confirmation token; the raw token is returned once.

CREATE TABLE checkout_confirmations (
    id                       UUID          NOT NULL,
    user_id                  UUID          NOT NULL,
    cart_id                  UUID          NOT NULL,
    cart_version             BIGINT        NOT NULL,
    delivery_address_id      UUID          NOT NULL,
    confirmation_token_hash  VARCHAR(64)   NOT NULL,
    currency                 CHAR(3)       NOT NULL,
    item_total               NUMERIC(10,2) NOT NULL,
    delivery_fee             NUMERIC(10,2) NOT NULL,
    taxes                    NUMERIC(10,2) NOT NULL,
    grand_total              NUMERIC(10,2) NOT NULL,
    snapshot_hash            VARCHAR(64)   NOT NULL,
    expires_at               TIMESTAMPTZ   NOT NULL,
    used_at                  TIMESTAMPTZ   NULL,
    used_checkout_group_id   UUID          NULL,
    created_at               TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_checkout_confirmations PRIMARY KEY (id),
    CONSTRAINT uk_checkout_confirmations_token_hash UNIQUE (confirmation_token_hash),
    CONSTRAINT fk_checkout_confirmations_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_checkout_confirmations_cart_id__carts_id
        FOREIGN KEY (cart_id) REFERENCES carts (id) ON DELETE RESTRICT,
    CONSTRAINT fk_checkout_confirmations_delivery_address_id__delivery_addresses_id
        FOREIGN KEY (delivery_address_id) REFERENCES delivery_addresses (id) ON DELETE RESTRICT,
    CONSTRAINT fk_checkout_confirmations_checkout_group_id__checkout_groups_id
        FOREIGN KEY (used_checkout_group_id) REFERENCES checkout_groups (id) ON DELETE RESTRICT,
    CONSTRAINT ck_checkout_confirmations_cart_version CHECK (cart_version >= 0),
    CONSTRAINT ck_checkout_confirmations_item_total CHECK (item_total >= 0),
    CONSTRAINT ck_checkout_confirmations_delivery_fee CHECK (delivery_fee >= 0),
    CONSTRAINT ck_checkout_confirmations_taxes CHECK (taxes >= 0),
    CONSTRAINT ck_checkout_confirmations_grand_total CHECK (grand_total >= 0),
    CONSTRAINT ck_checkout_confirmations_used_consistency
        CHECK ((used_at IS NULL AND used_checkout_group_id IS NULL)
            OR (used_at IS NOT NULL AND used_checkout_group_id IS NOT NULL))
);

CREATE INDEX ix_checkout_confirmations_user_id_created_at
    ON checkout_confirmations (user_id, created_at DESC);

CREATE INDEX ix_checkout_confirmations_cart_id
    ON checkout_confirmations (cart_id);
