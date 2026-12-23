-- V8: A cart may contain dishes from multiple restaurants.
-- Restaurant association is derived from cart_items -> dishes.
ALTER TABLE carts DROP CONSTRAINT fk_carts_restaurant_id__restaurants_id;
ALTER TABLE carts DROP COLUMN restaurant_id;
