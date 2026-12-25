# API Contracts

Read-only analysis of the Spring Boot backend in `../Twiggy-Genie-Backend`. Contracts below are verified against controller, DTO, service, security, and exception-handler source code.

## Global Conventions

- Base API prefix: `/api/v1` for application endpoints; `/api/eval` for the evaluation-token endpoint (source: controllers under `src/main/java/com/twiggy/genie/*/controller/`).
- JSON content type for request/response bodies.
- Success envelope (most endpoints): `ApiResponse<T>` = `{ "success": true, "message": string, "data": <T> }` (source: `src/main/java/com/twiggy/genie/dto/response/ApiResponse.java`).
- Error envelope: `ApiErrorResponse` = `{ "success": false, "message": string, "errors": {field: message} }`; `errors` is omitted when empty (`@JsonInclude(NON_EMPTY)`) (source: `src/main/java/com/twiggy/genie/dto/response/ApiErrorResponse.java`).
- Validation errors return HTTP 400 with `message: "Validation failed"` and per-field `errors` map (source: `GlobalExceptionHandler.handleValidation`).
- Pagination envelope: `PageResponse<T>` = `{ "content": [...], "page": int, "size": int, "totalElements": long, "totalPages": int, "first": bool, "last": bool }` (source: `src/main/java/com/twiggy/genie/dto/response/PageResponse.java`).
- Authentication: Bearer JWT in `Authorization: Bearer <token>` for protected endpoints. Missing/invalid token on protected endpoint yields 401 `{"success":false,"message":"Authentication required","errors":...omitted}` from security entry point; access denied yields 403 `Access denied` (source: `SecurityConfig`, `JwtAuthenticationFilter`).
- Identity is derived from JWT `sub` (UUID) by Spring Security context; user IDs are not accepted from clients (source: `CurrentUserService`, `JwtAuthenticationFilter`).

## Authentication (`/api/v1/auth`)

Source: `src/main/java/com/twiggy/genie/auth/controller/AuthController.java`, auth DTOs, `AuthService`, `RefreshTokenService`.

### POST `/api/v1/auth/register` (public)
- Auth: none.
- Request body `RegisterRequest`:
  - `email` (string, required, valid email, max 320). Normalized: trimmed + lowercased.
  - `password` (string, required, 8-72 chars) must contain uppercase, lowercase, digit, special char; regex `^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z0-9]).{8,72}$`. Password is not trimmed/normalized. Service also rejects passwords >72 UTF-8 bytes.
  - `displayName` (string, required, max 100, trimmed).
  - `phone` (string, optional, max 20, pattern `^\+?[0-9]{7,19}$`; blank becomes null).
  - Unknown fields ignored (`@JsonIgnoreProperties(ignoreUnknown=true)`).
- Success: `201 Created`, message `"Registration successful"`.
- Data `RegistrationResponse`: `{ "id": UUID, "email": string, "displayName": string, "role": "ROLE_CUSTOMER", "status": "ACTIVE" }`.
- Side effects: creates `AppUser` with CUSTOMER role only, creates `UserProfile` with `confirmationThreshold=2000.00` and null diet/city/budget.
- Errors: 400 validation/invalid registration (e.g. password >72 bytes), 409 duplicate email (`"An account with this email already exists"` via `DuplicateEmailException` / unique constraint mapping).

### POST `/api/v1/auth/login` (public)
- Auth: none.
- Request body `LoginRequest`: `email` (required, email, max 320, normalized), `password` (required, max 72). Unknown fields ignored.
- Success: `200 OK`, message `"Login successful"`.
- Data `LoginResponse`: `{ "accessToken": string(JWT), "refreshToken": string(opaque), "tokenType": "Bearer", "expiresIn": number(seconds) }`.
- Behavior: authenticates ACTIVE user by email+password; issues access JWT and opaque refresh token. Unknown email performs dummy BCrypt compare (timing mitigation). Unverified email is not blocked (active-status check only).
- Errors: 400 validation/malformed body, 401 invalid credentials (`InvalidCredentialsException`), 403 account unavailable (`AccountUnavailableException`).

### POST `/api/v1/auth/refresh` (public)
- Auth: none (endpoint permitAll) but requires valid refresh token in body.
- Request body `RefreshRequest`: `refreshToken` (required, max 512). Unknown fields ignored.
- Success: `200 OK`, message `"Token refreshed successfully"`.
- Data `RefreshResponse`: `{ "accessToken": string, "refreshToken": string, "tokenType": "Bearer", "expiresIn": number(seconds) }`.
- Behavior: rotates refresh token transactionally. Reuse of consumed/revoked token revokes family and returns 401 reuse-detected error. Expired/revoked-family/ownership-mismatch/invalid token returns 401 invalid refresh token. Inactive user returns 403 account unavailable.
- Errors: 400 validation, 401 invalid/reused refresh token, 403 account unavailable.

### POST `/api/v1/auth/logout` (authenticated)
- Auth: Bearer JWT required (any authenticated user; endpoint is not permitAll).
- Request body `LogoutRequest`: `refreshToken` (required, max 512).
- Success: `200 OK`, message `"Logout successful"`, `data: null`.
- Behavior: revokes the refresh-token family owning the supplied token. Token must belong to authenticated user; idempotent for repeated logout of same family.
- Errors: 400 validation, 401 missing/invalid JWT, 401 invalid refresh token, 403 refresh-token ownership mismatch / access denied.

## Evaluation Token (`/api/eval`)

Source: `src/main/java/com/twiggy/genie/auth/controller/EvalTokenController.java`, `EvalTokenService`, `SecurityConfig`, `application.yml`.

### POST `/api/eval/token` (public, feature-gated)
- Availability: only when `twiggy.eval.enabled=true` (`EVAL_TOKEN_ENABLED`). Controller is conditional; security permitAll for this path is also only added when eval is enabled.
- Request body `EvalTokenRequest`:
  - `diet` (string, required). Accepted values (case-insensitive, trimmed): `veg` -> `VEG`, `jain` -> `JAIN`, `eggetarian` -> `EGG`, `nonveg` -> `NONVEG`.
  - `allergens` (array of string, required, not null; entries not blank). Each value parsed as `Allergen` enum name case-insensitively (`DAIRY, GLUTEN, SOY, PEANUT, TREE_NUT, EGG, SHELLFISH`).
  - `city` (string, required, max 50).
  - `budget` (number, required, > 0, <= 99999999.99).
- Success: `200 OK` with raw body `EvalTokenResponse` = `{ "token": "<jwt>" }` (not wrapped in `ApiResponse`).
- Side effects: creates a new ACTIVE CUSTOMER user with random eval email (`eval-<uuid>@eval.twiggy.local`) and random password hash; stores selected allergens on user; creates profile with diet/city/budget and `confirmationThreshold=2000.00`; issues access token (no refresh token returned).
- Errors: 400 validation/invalid diet/allergen, 404/405 depending on disabled mapping; when disabled, endpoint should not be exposed as permitAll.

## Current User (`/api/v1/users/me`)

Source: `UserController`, `UserService`, `UpdateUserProfileRequest`, `CurrentUserResponse`, `UserMapper`.

### GET `/api/v1/users/me` (authenticated)
- Success: `200 OK`, message `"User profile retrieved successfully"`.
- Data `CurrentUserResponse`: `{ "id": UUID, "email": string, "displayName": string, "phone": string|null, "dietType": "VEG"|"NONVEG"|"EGG"|"JAIN"|null, "city": string|null, "budgetLimit": number|null, "confirmationThreshold": number }`.
- Notes: excludes password hash, roles, status, email verification state, and allergens.
- Errors: 401 unauthenticated, 404 user/profile not found.

### PUT `/api/v1/users/me` (authenticated)
- Request body `UpdateUserProfileRequest` (full replacement of preference fields; unknown fields ignored):
  - `dietType` (enum `VEG|NONVEG|EGG|JAIN`, optional; null clears).
  - `city` (string, optional, max 50; blank/null clears).
  - `budgetLimit` (number, optional, >=0, <=99999999.99; null clears).
  - `confirmationThreshold` (number, required, >=0, <=99999999.99).
- Success: `200 OK`, message `"User profile updated successfully"`, data `CurrentUserResponse`.
- Errors: 400 validation, 401 unauthenticated, 404 user/profile not found.

## Delivery Addresses (`/api/v1/users/me/addresses`)

Source: `DeliveryAddressController`, `DeliveryAddressService`, address DTOs.

### POST `/api/v1/users/me/addresses` (authenticated)
- Request body `CreateAddressRequest`:
  - `label` optional, normalized uppercase, allowed `HOME|WORK|OTHER`.
  - `line1` required, max 200.
  - `line2` optional, max 200.
  - `city` required, max 50.
  - `state` optional, max 50.
  - `postalCode` optional, max 10, pattern `^[0-9]{6}$` when present.
  - `lat` optional, -90..90, max 6 decimal places.
  - `lng` optional, -180..180, max 6 decimal places. `lat` and `lng` must be provided together.
  - `contactPhone` optional, max 20, pattern `^\+?[0-9]{7,19}$`.
  - `isDefault` boolean (default false by Java primitive deserialization if omitted).
- Success: `201 Created`, message `"Address created successfully"`.
- Data `AddressResponse`: `{id,label,line1,line2,city,state,postalCode,lat,lng,contactPhone,isDefault}`.
- Behavior: first active address becomes default; `isDefault=true` clears previous active default. Uses user-row locking and flush to preserve single-default invariant.
- Errors: 400 validation/invalid coordinate pair, 401, 404 user not found.

### GET `/api/v1/users/me/addresses` (authenticated)
- Success: `200 OK`, message `"Addresses retrieved successfully"`.
- Data: array of `AddressResponse` (active addresses only), sorted default-first then `createdAt` then `id`.

### GET `/api/v1/users/me/addresses/{id}` (authenticated)
- Path: `id` UUID.
- Success: `200 OK`, message `"Address retrieved successfully"`, data `AddressResponse`.
- Errors: 401, 404 address not found (also for non-owned/inactive).

### PUT `/api/v1/users/me/addresses/{id}` (authenticated)
- Request body `UpdateAddressRequest`: same fields as create except no `isDefault`.
- Success: `200 OK`, message `"Address updated successfully"`.
- Behavior: updates details only; does not change default flag.
- Errors: 400 validation/invalid coordinate pair, 401, 404.

### DELETE `/api/v1/users/me/addresses/{id}` (authenticated)
- Success: `204 No Content` (no body).
- Behavior: soft-deactivates address. If default deactivated, promotes oldest remaining active address (by createdAt,id) as default.
- Errors: 401, 404.

### PATCH `/api/v1/users/me/addresses/{id}/default` (authenticated)
- Success: `200 OK`, message `"Default address updated successfully"`, data `AddressResponse`.
- Behavior: makes selected active address the sole default.
- Errors: 401, 404.

## Restaurants (`/api/v1/restaurants`)

Source: `RestaurantController`, `RestaurantSearchRequest`, `RestaurantService`, `RestaurantRepository`, response DTOs.

### GET `/api/v1/restaurants` (authenticated)
- Query params (`RestaurantSearchRequest`, bound via `@ModelAttribute`):
  - `name` optional, max 120 (contains match, case-insensitive).
  - `city` optional, max 50 (case-insensitive exact match).
  - `cuisine` optional, max 50 (case-insensitive exact match).
  - `minRating` optional, 0.0..5.0.
  - `priceBand` optional integer 1..4.
  - `isOpen` optional boolean. When present, compared against current-time open/close window and `isOpen` flag (supports overnight windows via `closesNextDay`).
  - `veg` optional boolean. When true, requires restaurant to have at least one available `VEG` dish.
  - `maxEtaMinutes` optional integer 1..600. Requires `lat` and `lng`.
  - `lat` optional, -90..90; `lng` optional, -180..180. `lat` and `lng` must be provided together.
  - `page` optional, default 0, min 0, max 1,000,000.
  - `size` optional, default 20, min 1, max 50.
  - `sort` optional, max 100. Allowed fields (case-insensitive): `id,name,city,cuisine,rating,priceBand,isOpen`. Format: `field,asc|desc` or `field`; default `rating,desc` then `id,asc`.
- Success: `200 OK`, message `"Restaurants retrieved successfully"`, data `PageResponse<RestaurantSummaryResponse>`.
- `RestaurantSummaryResponse`: `{id,name,city,cuisine,rating,priceBand,isOpen,openHours,openTime,closeTime,closesNextDay}`.
- Errors: 400 invalid search parameter/validation (e.g. missing lat/lng for ETA, invalid sort), 401.

### GET `/api/v1/restaurants/{id}` (authenticated)
- Success: `200 OK`, message `"Restaurant retrieved successfully"`, data `RestaurantDetailResponse`.
- `RestaurantDetailResponse`: summary fields plus `{description,lat,lng}`.
- Errors: 401, 404 restaurant not found.

## Dishes (`/api/v1`)

Source: `DishController`, `DishSearchRequest`, `DishService`, `DishRepository`, `DishResponse`.

### GET `/api/v1/restaurants/{restaurantId}/dishes` (authenticated)
- Path: `restaurantId` string.
- Query params (`DishSearchRequest`): `restaurantId` (optional; if provided must match path), `name` (max 150), `vegType` (`VEG|NON_VEG|EGG`, also accepts `NONVEG`), `jainFriendly` (bool), `allergens` (list/string CSV, max 20 entries), `excludeAllergens` (list/string CSV, max 20), `minPrice`/`maxPrice` (>=0, <=99999999.99), `spiceLevel` (0..5), `isAvailable` (bool), `page` default 0, `size` default 20 max 50, `sort` max 100.
- Allowed sort fields: `id,name,price,rating,prepMinutes,spiceLevel,isAvailable`; default `rating,desc,id,asc`.
- Success: `200 OK`, message `"Dishes retrieved successfully"`, data `PageResponse<DishResponse>`.
- Errors: 400 invalid params (unsupported vegType/allergen, overlap include/exclude, minPrice>maxPrice, invalid sort), 401, 404 restaurant not found.

### GET `/api/v1/dishes` (authenticated)
- Same query params as above; `restaurantId` may be supplied as query param.
- Success message `"Dishes retrieved successfully"`.

### GET `/api/v1/dishes/{dishId}` (authenticated)
- Success: `200 OK`, message `"Dish retrieved successfully"`, data `DishResponse`.
- `DishResponse`: `{id,name,restaurantId,restaurantName,vegType,jainFriendly,spiceLevel,price,prepMinutes,rating,isAvailable,allergens,allergensDeclared}`.
- `allergensDeclared=false` means unknown/undeclared (not confirmed safe). `allergens` is a set of `Allergen` enum values.
- Errors: 401, 404 dish not found.

## Cart (`/api/v1/cart`)

Source: `CartController`, `CartService`, `DishEligibilityValidator`, cart DTOs.

### GET `/api/v1/cart` (authenticated)
- Success: `200 OK`, message `"Cart retrieved successfully"`, data `CartResponse`.
- `CartResponse`: `{ "id": UUID, "status": "ACTIVE"|"CHECKED_OUT"|"ABANDONED", "restaurantGroups": [RestaurantCartGroupResponse], "subtotal": number, "totalItems": long, "totalRestaurants": int }`.
- `RestaurantCartGroupResponse`: `{ "restaurantId": string, "restaurantName": string, "items": [CartItemResponse], "restaurantSubtotal": number }`.
- `CartItemResponse`: `{ "itemId": UUID, "dishId": string, "dishName": string, "quantity": int, "unitPrice": number, "subtotal": number }`.
- Behavior: returns active cart for user; creates one if absent.

### POST `/api/v1/cart/items` (authenticated)
- Request body `AddCartItemRequest`: `{ "dishId": string(required,max 10), "quantity": int(required,1..999) }`.
- Success: `200 OK`, message `"Item added to cart successfully"`, data `CartResponse`.
- Behavior: validates dish eligibility (restaurant open now, dish available, dietary preference compatibility, allergen safety based on declared allergens/user allergens). Enforces max quantity 999 per line (including merge). Enforces user budget limit on cart subtotal when profile budget is set. Merges quantity when same dish already in cart.
- Errors: 400 validation, 401, 404 dish/user/profile not found, 409 cart business/conflict (closed restaurant, unavailable dish, dietary mismatch, allergen conflict/unknown allergen info, budget exceeded, quantity exceeded).

### PUT `/api/v1/cart/items/{itemId}` (authenticated)
- Path: `itemId` UUID.
- Request body `UpdateCartItemRequest`: `{ "quantity": int(required,1..999) }`.
- Success: `200 OK`, message `"Cart item updated successfully"`.
- Behavior: revalidates dish eligibility and budget against new subtotal.
- Errors: 400/401/404/409 as applicable; 404 cart item not found.

### DELETE `/api/v1/cart/items/{itemId}` (authenticated)
- Success: `200 OK`, message `"Cart item removed successfully"`, data `CartResponse`.

### DELETE `/api/v1/cart` (authenticated)
- Success: `200 OK`, message `"Cart cleared successfully"`, data `CartResponse`.
- Behavior: clears active cart items.

## Checkout (`/api/v1/checkout`)

Source: `CheckoutController`, `CheckoutService`, `CheckoutFulfillmentService`, pricing config.

### POST `/api/v1/checkout/preview` (authenticated)
- Request body `CheckoutRequest`: `{ "addressId": UUID(required) }`.
- Success: `200 OK`, message `"Checkout preview calculated successfully"`.
- Data `CheckoutPreviewResponse`: `{ cartId, cartVersion, addressId, restaurantGroups, itemTotal, deliveryFee, taxes, grandTotal, currency, confirmationRequired, confirmationId, confirmationExpiresAt }`.
- `restaurantGroups[]`: `{ restaurantId, restaurantName, items: [{cartItemId,dishId,dishName,quantity,unitPrice,lineTotal}], itemTotal, deliveryFee, taxes, grandTotal }` (`CheckoutRestaurantPreviewResponse` / `CheckoutItemPreviewResponse`; exact item fields verified by DTO names in codebase usage).
- Behavior: requires non-empty active cart and owned active delivery address. Revalidates dish eligibility and budget. Calculates pricing per restaurant group: item total + flat delivery fee per restaurant + tax on item total only. Confirmation required when `grandTotal > profile.confirmationThreshold`. Creates stored confirmation with TTL (`twiggy.checkout.confirmation-ttl-minutes`, default 15, must be >0) and returns `confirmationId` (token) and expiry.
- Errors: 400 validation, 401, 404 address/user/profile not found, 409 cart business/conflict (empty cart, eligibility/budget failures).

### POST `/api/v1/checkout/confirm` (authenticated)
- Request body `PlaceOrderRequest`: `{ "addressId": UUID(required), "confirmationId": UUID(required), "confirm": true(required, must be true) }`.
- Success: `200 OK`, message `"Order placed successfully"`, data `CheckoutDetailResponse`.
- `CheckoutDetailResponse`: `{ checkoutId, cartId, orders: [OrderDetailResponse], itemTotal, deliveryFee, taxes, grandTotal, currency, createdAt }`.
- Behavior: validates confirmation token ownership, expiry, unused state, address/cart match, cart version, and snapshot hash/totals/currency. Locks active cart, rejects if cart already checked out or checkout group exists. Creates checkout group + group items from cart snapshot, marks cart `CHECKED_OUT`, fulfills checkout by creating one `CustomerOrder` per restaurant (status `PLACED`, payment status `NOT_REQUIRED`), creates order items and initial status history entry (`fromStatus=null`, to `PLACED`, actor `CUSTOMER`, note "Order placed by customer"). Marks confirmation used. Idempotent return when confirmation already used for same user/checkout.
- Errors: 400 validation, 401, 404 confirmation ownership maps to not found/conflict as coded, 409 checkout conflict (invalid/expired/used mismatch, cart changed, already checked out, snapshot/totals changed).

## Orders (`/api/v1`)

Source: `OrderController`, `OrderService`, `RefundService`, order DTOs.

### GET `/api/v1/orders` (authenticated)
- Query params `OrderHistoryRequest`: `page` default 0 (0..1,000,000), `size` default 20 (1..50), `sort` max 100.
- Allowed sort fields: `id,createdAt,grandTotal`; default `createdAt,desc,id,asc`.
- Success: `200 OK`, message `"Orders retrieved successfully"`, data `PageResponse<OrderHistoryResponse>`.
- `OrderHistoryResponse`: `{ checkoutId, createdAt, grandTotal, currency, orders: [OrderHistoryEntryResponse] }`.
- `OrderHistoryEntryResponse`: `{ orderId, restaurantId, restaurantName, status, grandTotal, itemCount }`.
- Behavior: history is grouped by checkout group for the authenticated user.

### GET `/api/v1/orders/{orderId}` (authenticated)
- Path: `orderId` UUID.
- Success: `200 OK`, message `"Order retrieved successfully"`, data `OrderDetailResponse`.
- `OrderDetailResponse`: `{ orderId, checkoutId, restaurantId, restaurantName, status, paymentStatus, itemTotal, deliveryFee, taxes, discountTotal, grandTotal, currency, placedAt, cancelledAt, cancelReason, deliveryAddress, items, statusHistory }`.
- `deliveryAddress`: `{label,line1,line2,city,state,postalCode,lat,lng,contactPhone}` snapshot.
- `items[]`: `{itemId,dishId,dishName,vegType,jainFriendly,spiceLevel,unitPrice,quantity,lineTotal,allergens}`.
- `statusHistory[]`: `{fromStatus,toStatus,actorType,note,changedAt}`.
- Errors: 401, 404 order not found (non-owned also not found).

### GET `/api/v1/orders/{orderId}/tracking` (authenticated)
- Success: `200 OK`, message `"Order tracking retrieved successfully"`, data `OrderTrackingResponse`.
- `OrderTrackingResponse`: `{ orderId, checkoutId, restaurantId, restaurantName, status, statusHistory[] }`.
- Errors: 401, 404.

### GET `/api/v1/checkouts/{checkoutId}` (authenticated)
- Success: `200 OK`, message `"Checkout retrieved successfully"`, data `CheckoutDetailResponse`.
- Errors: 401, 404.

### POST `/api/v1/orders/{orderId}/cancel` (authenticated)
- Request body `CancelOrderRequest`: `{ "reason": string optional, max 255 }` (blank becomes null; default reason `"Cancelled by customer"`).
- Success: `200 OK`, message `"Order cancelled successfully"`, data `OrderCancellationResponse`.
- `OrderCancellationResponse`: `{ order: OrderDetailResponse, refund: RefundResponse|null }`.
- Behavior: only customer-owned order in `PLACED` or `ACCEPTED` can be cancelled; transitions to `CANCELLED` and appends status history (`actorType=CUSTOMER`). Refund is currently `null` because payment gateway/refund creation is removed from active workflow.
- Errors: 400 validation, 401, 404, 409 invalid order state (`"Order can no longer be cancelled"`).

### POST `/api/v1/checkouts/{checkoutId}/cancel` (authenticated)
- Request body `CancelOrderRequest` (same as order cancel).
- Success: `200 OK`, message `"Checkout cancelled successfully"`, data `CheckoutCancellationResponse`.
- `CheckoutCancellationResponse`: `{ checkout: CheckoutDetailResponse, refund: RefundResponse|null }`.
- Behavior: locks checkout orders for user. If any non-cancelled order is not cancellable (not PLACED/ACCEPTED), request fails with conflict/invalid state. Cancels all non-cancelled cancellable orders; already-cancelled orders are skipped. No refund records created.
- Errors: 400, 401, 404, 409 (`Checkout has no orders` / contains non-cancellable order / invalid state).

## Refunds (`/api/v1/refunds`)

Source: `RefundController`, `RefundService`, refund DTOs.

### GET `/api/v1/refunds` (authenticated)
- Query params `RefundHistoryRequest`: `page` default 0, `size` default 20 (1..50), `sort` max 100.
- Allowed sort fields: `id,createdAt,updatedAt,amount,status`; default `createdAt,desc,id,asc`.
- Success: `200 OK`, message `"Refunds retrieved successfully"`, data `PageResponse<RefundResponse>`.
- `RefundResponse`: `{ refundId, paymentAttemptId, checkoutId, orderId, razorpayRefundId, amount, currency, status, reason, createdAt, updatedAt }`.

### GET `/api/v1/refunds/{refundId}` (authenticated)
- Success: `200 OK`, message `"Refund retrieved successfully"`, data `RefundResponse`.
- Errors: 401, 404.

### GET `/api/v1/orders/{orderId}/refunds` (authenticated)
- Success: `200 OK`, message `"Order refunds retrieved successfully"`, data `List<RefundResponse>`.
- Errors: 401, 404 (if order not owned/found).

## Restaurant Order Operations (`/api/v1/restaurants/{restaurantId}/orders`)

Source: `RestaurantOrderController`, `RestaurantOrderService`, `OrderStatusPolicy`.

These endpoints are authenticated but additionally require the current user to be an operator for the restaurant (`restaurant_operators` mapping). Non-operators receive 403.

### GET `/api/v1/restaurants/{restaurantId}/orders` (restaurant operator)
- Query params `RestaurantOrderSearchRequest`: `status` optional (`OrderStatus`), `page` default 0, `size` default 20, `sort` max 100.
- Allowed sort: `id,createdAt,grandTotal,status`; default `createdAt,desc,id,asc`.
- Success: `200 OK`, message `"Restaurant orders retrieved successfully"`, data `PageResponse<RestaurantOrderSummaryResponse>`.
- `RestaurantOrderSummaryResponse`: `{orderId,checkoutId,restaurantId,restaurantName,status,paymentStatus,itemTotal,deliveryFee,taxes,grandTotal,currency,placedAt}`.

### GET `/api/v1/restaurants/{restaurantId}/orders/{orderId}` (restaurant operator)
- Success: `200 OK`, message `"Restaurant order retrieved successfully"`, data `OrderDetailResponse`.

### POST `/api/v1/restaurants/{restaurantId}/orders/{orderId}/accept` (restaurant operator)
- Success: `200 OK`, message `"Order accepted successfully"`, data `OrderDetailResponse`.
- Behavior: allowed only when current status is `PLACED`; transitions to `ACCEPTED`.

### POST `/api/v1/restaurants/{restaurantId}/orders/{orderId}/reject` (restaurant operator)
- Request body optional `RejectOrderRequest`: `{ "reason": string optional, max 255 }`. Default reason `"Rejected by restaurant"`.
- Success: `200 OK`, message `"Order rejected successfully"`, data `OrderDetailResponse`.
- Behavior: allowed only when current status is `PLACED`; transitions to `REJECTED`; attempts refund preparation hook but active workflow is no-op (no refund record created).

### PATCH `/api/v1/restaurants/{restaurantId}/orders/{orderId}/status` (restaurant operator)
- Request body `UpdateOrderStatusRequest`: `{ "status": OrderStatus(required) }`.
- Allowed target statuses only: `PREPARING`, `OUT_FOR_DELIVERY`, `DELIVERED`.
- Valid transitions enforced: `ACCEPTED->PREPARING`, `PREPARING->OUT_FOR_DELIVERY`, `OUT_FOR_DELIVERY->DELIVERED`.
- Success: `200 OK`, message `"Order status updated successfully"`, data `OrderDetailResponse`.
- Errors: 400 validation, 401, 403 non-operator, 404 order not found for restaurant, 409 invalid order state.

## Notes / Gaps

- No public OpenAPI spec was used as source of truth; contracts above are from code.
- Some response fields for checkout preview item (`CheckoutItemPreviewResponse`) were not fully opened in this pass; field names should be confirmed against `src/main/java/com/twiggy/genie/checkout/dto/response/CheckoutItemPreviewResponse.java` before client generation.
- Payment attempt endpoints/controllers were not found in scanned controllers; payment status exists on orders and defaults to `NOT_REQUIRED` in fulfillment.
