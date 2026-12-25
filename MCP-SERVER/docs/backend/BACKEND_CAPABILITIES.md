# Backend Capabilities (Read-only Analysis)

Sources: controllers, services, security/config, enums, DTOs in `../Twiggy-Genie-Backend`.

## Implemented Backend Functionality

### Authentication / Session
- Customer registration (creates ACTIVE CUSTOMER + default profile).
- Login with email/password, returns access JWT + opaque refresh token.
- Refresh token rotation with reuse detection and family revocation.
- Logout revokes refresh-token family (authenticated user must own token).
- Eval token issuance (feature-gated) creating synthetic eval user/profile and access JWT.

### User Profile
- Get current user profile (identity + food preference fields).
- Update current user food preferences (dietType, city, budgetLimit, confirmationThreshold).

### Address Management
- Create/list/get/update/deactivate delivery addresses.
- Set default address.
- Active-address-only reads; default-address invariant maintained.

### Discovery
- Restaurant search with filters (name/city/cuisine/rating/priceBand/isOpen/veg/ETA+lat/lng), pagination, sorting.
- Restaurant detail by ID.
- Dish search globally or by restaurant, with dietary/allergen/price/spice/availability filters, pagination, sorting.
- Dish detail by ID.

### Cart
- Get/create active cart.
- Add/update/remove/clear cart items.
- Cart groups by restaurant in response.
- Eligibility enforcement (restaurant open, dish available, diet, allergen, budget).
- Quantity cap 999.

### Checkout / Ordering
- Checkout preview with pricing breakdown, confirmation requirement/ID/expiry.
- Confirm checkout to place orders (one order per restaurant) from cart snapshot.
- Checkout detail retrieval.
- Order history (checkout-grouped), order detail, order tracking timeline.

### Cancellation / Refunds
- Customer cancel order (PLACED/ACCEPTED only).
- Customer cancel checkout (cancels cancellable orders in checkout).
- Refund history/detail and order refund listing endpoints exist (read-only over stored refund records).

### Restaurant Operations (operator-restricted)
- List restaurant orders, view detail.
- Accept/reject orders.
- Update order status to PREPARING/OUT_FOR_DELIVERY/DELIVERED with transition enforcement.

## Candidate Customer-Facing MCP Capabilities

(Recommendation based on implemented, user-scoped endpoints.)

- `auth_login` / token bootstrap support (or accept externally supplied token). Avoid exposing register unless needed.
- `get_current_user_profile`, `update_food_preferences`.
- `list_addresses`, `create_address`, `update_address`, `delete_address`, `set_default_address`.
- `search_restaurants`, `get_restaurant_details`.
- `search_dishes`, `list_restaurant_dishes`, `get_dish_details`.
- `get_cart`, `add_cart_item`, `update_cart_item`, `remove_cart_item`, `clear_cart`.
- `preview_checkout`, `confirm_checkout`, `get_checkout`.
- `list_orders`, `get_order_detail`, `get_order_tracking`.
- `cancel_order`, `cancel_checkout`.
- `list_refunds`, `get_refund`, `list_order_refunds` (low priority; current workflow returns no new refunds).

## Administrative / Restricted Endpoints (should remain restricted)

- `/api/eval/token`: evaluation-only, feature-gated; never expose as general customer capability in production.
- `/api/v1/restaurants/{restaurantId}/orders/**`: restaurant-operator only (resource-level authorization). Not a customer-facing MCP capability.
- Any future/admin endpoints not present should not be invented.
- Auth/register/login/refresh/logout are sensitive; MCP should handle credentials/tokens securely and avoid exposing raw tokens unnecessarily.

## Missing Capabilities / Integration Risks

- No endpoint to read/update user allergens or phone/display name; allergens only set via eval token or internal data.
- No payment capture/gateway endpoints in controllers; order paymentStatus is set to `NOT_REQUIRED` and refund creation is intentionally no-op.
- No explicit "current cart" address selection beyond checkout request; checkout requires addressId.
- No order rating/review/chat/support endpoints.
- ETA filter requires client lat/lng; MCP needs location source or must omit `maxEtaMinutes`.
- Allergen safety is conservative but based on declared allergens (may be partial/undeclared); MCP must not claim allergen-free guarantee.
- Restaurant `isOpen` filter/search uses server current time; "open now" can differ from user expectation/timezone.
- Checkout preview item DTO fields were not fully inspected (`CheckoutItemPreviewResponse`); confirm before schema hardening.
- Eval token creates new users and stores allergens/budget/city; useful for eval but risky if enabled outside controlled env.
- No observed rate limiting/idempotency keys for cart mutations besides confirmation/checkout guards.

## Source References (key)

- Security: `src/main/java/com/twiggy/genie/security/SecurityConfig.java`, `JwtAuthenticationFilter.java`, `JwtService.java`, `JwtConfig.java`, `CurrentUserService.java`.
- Errors: `src/main/java/com/twiggy/genie/exception/GlobalExceptionHandler.java`, `dto/response/ApiErrorResponse.java`.
- Auth: `auth/controller/AuthController.java`, `auth/controller/EvalTokenController.java`, `auth/service/*`.
- User/Address: `user/controller/UserController.java`, `address/controller/DeliveryAddressController.java`.
- Discovery: `restaurant/controller/RestaurantController.java`, `dish/controller/DishController.java`, `RestaurantService.java`, `DishService.java`.
- Cart/Checkout/Orders: `cart/controller/CartController.java`, `checkout/controller/CheckoutController.java`, `order/controller/OrderController.java`, `refund/controller/RefundController.java`, `restaurant/controller/RestaurantOrderController.java`.
- Config: `src/main/resources/application.yml`, `config/PricingProperties.java`.
