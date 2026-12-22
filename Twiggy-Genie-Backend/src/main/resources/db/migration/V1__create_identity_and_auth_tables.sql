-- V1: Identity and authentication tables

CREATE TABLE app_users (
    id              UUID         NOT NULL,
    email           VARCHAR(320) NOT NULL,
    password_hash   VARCHAR(100) NOT NULL,
    display_name    VARCHAR(100) NOT NULL,
    phone           VARCHAR(20)  NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    email_verified  BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_app_users PRIMARY KEY (id),
    CONSTRAINT uk_app_users_email UNIQUE (email),
    CONSTRAINT ck_app_users_status CHECK (status IN ('ACTIVE', 'DISABLED', 'LOCKED'))
);

CREATE UNIQUE INDEX ix_app_users_phone_unique
    ON app_users (phone)
    WHERE phone IS NOT NULL;

CREATE TABLE user_roles (
    user_id UUID        NOT NULL,
    role    VARCHAR(30) NOT NULL,
    CONSTRAINT pk_user_roles PRIMARY KEY (user_id, role),
    CONSTRAINT fk_user_roles_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_user_roles_role CHECK (role IN ('ROLE_CUSTOMER', 'ROLE_ADMIN'))
);

CREATE INDEX ix_user_roles_user_id ON user_roles (user_id);

CREATE TABLE user_profiles (
    user_id                UUID          NOT NULL,
    diet_type              VARCHAR(20)   NULL,
    city                   VARCHAR(50)   NULL,
    budget_limit           NUMERIC(10,2) NULL,
    confirmation_threshold NUMERIC(10,2) NOT NULL DEFAULT 2000.00,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_user_profiles PRIMARY KEY (user_id),
    CONSTRAINT fk_user_profiles_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_user_profiles_diet_type
        CHECK (diet_type IS NULL OR diet_type IN ('VEG', 'NONVEG', 'EGG', 'JAIN')),
    CONSTRAINT ck_user_profiles_budget_limit
        CHECK (budget_limit IS NULL OR budget_limit >= 0),
    CONSTRAINT ck_user_profiles_confirmation_threshold
        CHECK (confirmation_threshold >= 0)
);

CREATE TABLE user_allergens (
    user_id  UUID        NOT NULL,
    allergen VARCHAR(30) NOT NULL,
    CONSTRAINT pk_user_allergens PRIMARY KEY (user_id, allergen),
    CONSTRAINT fk_user_allergens_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE CASCADE,
    CONSTRAINT ck_user_allergens_allergen
        CHECK (allergen IN ('dairy', 'gluten', 'soy', 'peanut', 'tree_nut', 'egg', 'shellfish'))
);

CREATE TABLE delivery_addresses (
    id            UUID          NOT NULL,
    user_id       UUID          NOT NULL,
    label         VARCHAR(30)   NULL,
    line1         VARCHAR(200)  NOT NULL,
    line2         VARCHAR(200)  NULL,
    city          VARCHAR(50)   NOT NULL,
    state         VARCHAR(50)   NULL,
    postal_code   VARCHAR(10)   NULL,
    lat           NUMERIC(9,6)  NULL,
    lng           NUMERIC(9,6)  NULL,
    contact_phone VARCHAR(20)   NULL,
    is_default    BOOLEAN       NOT NULL DEFAULT FALSE,
    is_active     BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_delivery_addresses PRIMARY KEY (id),
    CONSTRAINT fk_delivery_addresses_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE RESTRICT
);

CREATE INDEX ix_delivery_addresses_user_id ON delivery_addresses (user_id);

CREATE UNIQUE INDEX uk_delivery_addresses_user_default_active
    ON delivery_addresses (user_id)
    WHERE is_default = TRUE AND is_active = TRUE;

CREATE TABLE refresh_token_families (
    id            UUID        NOT NULL,
    user_id       UUID        NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    revoked_at    TIMESTAMPTZ NULL,
    revoke_reason VARCHAR(50) NULL,
    CONSTRAINT pk_refresh_token_families PRIMARY KEY (id),
    CONSTRAINT fk_refresh_token_families_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE CASCADE
);

CREATE INDEX ix_refresh_token_families_user_id_revoked_at
    ON refresh_token_families (user_id, revoked_at);

CREATE TABLE refresh_tokens (
    id                   UUID         NOT NULL,
    family_id            UUID         NOT NULL,
    user_id              UUID         NOT NULL,
    token_hash           VARCHAR(128) NOT NULL,
    jti                  VARCHAR(64)  NOT NULL,
    parent_token_id      UUID         NULL,
    replaced_by_token_id UUID         NULL,
    issued_at            TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    expires_at           TIMESTAMPTZ  NOT NULL,
    used_at              TIMESTAMPTZ  NULL,
    revoked_at           TIMESTAMPTZ  NULL,
    revoke_reason        VARCHAR(50)  NULL,
    user_agent           VARCHAR(255) NULL,
    ip_address           VARCHAR(45)  NULL,
    CONSTRAINT pk_refresh_tokens PRIMARY KEY (id),
    CONSTRAINT fk_refresh_tokens_family_id__refresh_token_families_id
        FOREIGN KEY (family_id) REFERENCES refresh_token_families (id) ON DELETE CASCADE,
    CONSTRAINT fk_refresh_tokens_user_id__app_users_id
        FOREIGN KEY (user_id) REFERENCES app_users (id) ON DELETE CASCADE,
    CONSTRAINT fk_refresh_tokens_parent_token_id__refresh_tokens_id
        FOREIGN KEY (parent_token_id) REFERENCES refresh_tokens (id) ON DELETE SET NULL,
    CONSTRAINT fk_refresh_tokens_replaced_by_token_id__refresh_tokens_id
        FOREIGN KEY (replaced_by_token_id) REFERENCES refresh_tokens (id) ON DELETE SET NULL,
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT uk_refresh_tokens_jti UNIQUE (jti),
    CONSTRAINT ck_refresh_tokens_expires_after_issued CHECK (expires_at > issued_at)
);

CREATE INDEX ix_refresh_tokens_user_id_expires_at
    ON refresh_tokens (user_id, expires_at);

CREATE INDEX ix_refresh_tokens_family_id_issued_at
    ON refresh_tokens (family_id, issued_at);

CREATE INDEX ix_refresh_tokens_family_id_active
    ON refresh_tokens (family_id)
    WHERE revoked_at IS NULL;
