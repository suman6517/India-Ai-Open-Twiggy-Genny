-- V2: Restaurants table

CREATE TABLE restaurants (
    id                VARCHAR(10)   NOT NULL,
    name              VARCHAR(120)  NOT NULL,
    city              VARCHAR(50)   NOT NULL,
    cuisine           VARCHAR(50)   NOT NULL,
    description       TEXT          NOT NULL,
    lat               NUMERIC(9,6)  NOT NULL,
    lng               NUMERIC(9,6)  NOT NULL,
    rating            NUMERIC(2,1)  NOT NULL,
    open_hours        VARCHAR(20)   NOT NULL,
    open_time         TIME          NOT NULL,
    close_time        TIME          NOT NULL,
    closes_next_day   BOOLEAN       NOT NULL DEFAULT FALSE,
    is_open           BOOLEAN       NOT NULL,
    price_band        SMALLINT      NOT NULL,
    source_updated_at TIMESTAMPTZ   NULL,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_restaurants PRIMARY KEY (id),
    CONSTRAINT ck_restaurants_rating CHECK (rating >= 0 AND rating <= 5),
    CONSTRAINT ck_restaurants_price_band CHECK (price_band BETWEEN 1 AND 4)
);

CREATE INDEX ix_restaurants_city ON restaurants (city);
CREATE INDEX ix_restaurants_cuisine ON restaurants (cuisine);
CREATE INDEX ix_restaurants_city_cuisine ON restaurants (city, cuisine);
CREATE INDEX ix_restaurants_is_open ON restaurants (is_open);
CREATE INDEX ix_restaurants_rating ON restaurants (rating);
