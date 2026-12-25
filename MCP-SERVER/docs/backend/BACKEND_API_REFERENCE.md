# Backend API Reference (Twiggy Genie)

Source of truth: Spring Boot controllers/DTOs/services in `Twiggy-Genie-Backend/src/main/java/com/twiggy/genie` (read-only audit, 2026-12-26). Do not invent fields/endpoints.

## Common conventions
- Base: `http://localhost:8080` (default).
- Auth: JWT Bearer access token in `Authorization: Bearer <accessToken>` (except public endpoints below).
- Success wrapper (most endpoints): `ApiResponse<T>` = `{"status":"success","message":"...","data":<T>}` (`dto/response/ApiResponse.java`).
- Error wrapper: `ApiErrorResponse` = `{"status":"error","message":"..."}` (`dto/response/ApiErrorResponse.java`, `exception/GlobalExceptionHandler.java`, `security/SecurityConfig` auth handlers).
- Pagination wrapper: `PageResponse<T>` = `{content,page,size,totalElements,totalPages,first,last}`.

## Public / auth endpoints

| Method | Path | Auth | Controller#method | Request DTO | Response |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/register` | Public | `auth.controller.AuthController#register` | `auth.dto.RegisterRequest` `{email,password,displayName,phone?}` | `201 ApiResponse<auth.dto.RegistrationResponse>` `{id,email,displayName,phone,createdAt}` |
| POST | `/api/v1/auth/login` | Public | `AuthController#login` | `auth.dto.LoginRequest` `{email,password}` | `ApiResponse<auth.dto.LoginResponse>` `{accessToken,refreshToken,tokenType,expiresIn}` |
| POST | `/api/v1/auth/refresh` | Public (valid refresh token) | `AuthController#refresh` | `auth.dto.RefreshTokenRequest` `{refreshToken}` | `ApiResponse<LoginResponse>` |
| POST | `/api/v1/auth/logout` | Public (body token) | `AuthController#logout` | `RefreshTokenRequest` `{refreshToken}` | `204 No Content` |
| POST | `/api/eval/token` | Public only when `twiggy.eval.enabled=true` (default false) | `auth.controller.EvalTokenController#issue` (`@ConditionalOnProperty`) | `auth.dto.EvalTokenRequest` `{diet,allergens,city,budget}` | **Plain** `auth.dto.EvalTokenResponse` `{token}` (no ApiResponse wrapper) |

### Eval token notes (implemented)
- Service: `auth.service.EvalTokenService#issue` (transactional). Creates fresh ACTIVE `ROLE_CUSTOMER` each request (`app_users`), saves `UserProfile` (diet/city/budget/confirmationThreshold default 2000.00), adds allergens to `user_allergens`, issues JWT via existing `security.JwtService`.
- Diet mapping (case-insensitive): `veg->VEG, jain->JAIN, eggetarian->EGG, nonveg->NONVEG`; invalid -> 400.
- Allergens parsed as `Allergen` enum names (e.g. `PEANUT`, `DAIRY`); invalid -> 400.
- Gated: `application.yml` `twiggy.eval.enabled=${EVAL_TOKEN_ENABLED:false}`; `SecurityConfig` permits path only when enabled.

## User/profile

| Method | Path | Auth | Controller#method | Request DTO | Response DTO |
|---|---|---|---|---|---|
| GET | `/api/v1/users/me` | JWT | `user.controller.UserController#getCurrentUser` | - | `ApiResponse<user.dto.response.CurrentUserResponse>` `{id,email,displayName,phone,dietType,city,budgetLimit,confirmationThreshold}` |
| PUT | `/api/v1/users/me` | JWT | `UserController#updateCurrentUser` | `user.dto.request.UpdateUserProfileRequest` `{dietType,city,budgetLimit,confirmationThreshold}` | `ApiResponse<CurrentUserResponse>` |
| GET | `/api/v1/users/me/allergies` | JWT | `UserController#getCurrentUserAllergies` | - | `ApiResponse<user.dto.response.UserAllergiesResponse>` `{allergens:[...]}` |
| PUT | `/api/v1/users/me/allergies` | JWT | `UserController#updateCurrentUserAllergies` | `user.dto.request.UpdateUserAllergiesRequest` `{allergens:[Allergen,...]}` | `ApiResponse<UserAllergiesResponse>` `{allergens:[...]}` (sorted by enum name) |

Allergy enum values: `DAIRY, GLUTEN, SOY, PEANUT, TREE_NUT, EGG, SHELLFISH`. PUT is full replacement; empty list clears allergies; duplicate/null values rejected (400); invalid enum rejected (400).

## Addresses

| Method | Path | Auth | Controller#method | Request DTO | Response DTO |
|---|---|---|---|---|---|
| POST | `/api/v1/users/me/addresses` | JWT | `address.controller.DeliveryAddressController#create` | `address.dto.request.CreateAddressRequest` | `201 ApiResponse<address.dto.response.AddressResponse>` |
| GET | `/api/v1/users/me/addresses` | JWT | `DeliveryAddressController#list` | - | `ApiResponse<List<AddressResponse>>` |
| GET | `/api/v1/users/me/addresses/{id}` | JWT | `DeliveryAddressController#get` | - | `ApiResponse<AddressResponse>` |
| PUT | `/api/v1/users/me/addresses/{id}` | JWT | `DeliveryAddressController#update` | `address.dto.request.UpdateAddressRequest` | `ApiResponse<AddressResponse>` |
| DELETE | `/api/v1/users/me/addresses/{id}` | JWT | `DeliveryAddressController#deactivate` | - | `204 No Content` |
| PATCH | `/api/v1/users/me/addresses/{id}/default` | JWT | `DeliveryAddressController#setDefault` | - | `ApiResponse<AddressResponse>` |

## Restaurants / dishes

| Method | Path | Auth | Controller#method | Request | Response |
|---|---|---|---|---|---|
| GET | `/api/v1/restaurants` | JWT | `restaurant.controller.RestaurantController#search` | Query `RestaurantSearchRequest` | `ApiResponse<PageResponse<RestaurantSummaryResponse>>` |
| GET | `/api/v1/restaurants/{id}` | JWT | `RestaurantController#details` | - | `ApiResponse<RestaurantDetailResponse>` |
| GET | `/api/v1/restaurants/{restaurantId}/dishes` | JWT | `dish.controller.DishController#listByRestaurant` | Query `DishSearchRequest` | `ApiResponse<PageResponse<DishResponse>>` |
| GET | `/api/v1/dishes` | JWT | `DishController#search` | Query `DishSearchRequest` | `ApiResponse<PageResponse<DishResponse>>` |
| GET | `/api/v1/dishes/{dishId}` | JWT | `DishController#details` | - | `ApiResponse<DishResponse>` |

### Restaurant search params (`restaurant.dto.request.RestaurantSearchRequest`)
`name, city, cuisine, minRating(0-5), priceBand(1-4), isOpen, veg, maxEtaMinutes, lat, lng, page(default 0), size(default 20,max 50), sort`.
- `veg=true`: only restaurants with an available VEG dish. `veg=false/null`: no veg-only filter.
- `maxEtaMinutes`: requires `lat` and `lng` (400 if missing). ETA = min available dish prep minutes (fallback 30) + Haversine distance travel minutes at 20 km/h.
- `isOpen`: uses actual time-based evaluation (Asia/Kolkata clock) + manual `isOpen` flag; overnight windows supported.

## Cart

| Method | Path | Auth | Controller#method | Request DTO | Response DTO |
|---|---|---|---|---|---|
| GET | `/api/v1/cart` | JWT | `cart.controller.CartController#getCart` | - | `ApiResponse<CartResponse>` |
| POST | `/api/v1/cart/items` | JWT | `CartController#addItem` | `cart.dto.request.AddCartItemRequest` `{dishId,quantity}` | `ApiResponse<CartResponse>` |
| PUT | `/api/v1/cart/items/{itemId}` | JWT | `CartController#updateItem` | `cart.dto.request.UpdateCartItemRequest` `{quantity}` | `ApiResponse<CartResponse>` |
| DELETE | `/api/v1/cart/items/{itemId}` | JWT | `CartController#removeItem` | - | `ApiResponse<CartResponse>` |
| DELETE | `/api/v1/cart` | JWT | `CartController#clearCart` | - | `ApiResponse<CartResponse>` |

## Checkout / orders

| Method | Path | Auth | Controller#method | Request DTO | Response DTO |
|---|---|---|---|---|---|
| POST | `/api/v1/checkout/preview` | JWT | `checkout.controller.CheckoutController#preview` | `checkout.dto.request.CheckoutPreviewRequest` `{addressId}` | `ApiResponse<CheckoutPreviewResponse>` (includes `confirmationId`, `confirmationExpiresAt`, totals, groups) |
| POST | `/api/v1/checkout/confirm` | JWT | `CheckoutController#confirm` | `checkout.dto.request.PlaceOrderRequest` `{addressId,confirmationId,confirm:true}` | `ApiResponse<CheckoutDetailResponse>` |
| GET | `/api/v1/orders` | JWT | `order.controller.OrderController#history` | Query `OrderHistoryRequest` `{page,size,sort}` | `ApiResponse<PageResponse<OrderHistoryResponse>>` |
| GET | `/api/v1/orders/{orderId}` | JWT | `OrderController#detail` | - | `ApiResponse<OrderDetailResponse>` |
| GET | `/api/v1/orders/{orderId}/tracking` | JWT | `OrderController#tracking` | - | `ApiResponse<OrderTrackingResponse>` `{orderId,checkoutId,restaurantId,restaurantName,status,statusHistory[]}` |
| GET | `/api/v1/checkouts/{checkoutId}` | JWT | `OrderController#checkout` | - | `ApiResponse<CheckoutDetailResponse>` |
| POST | `/api/v1/orders/{orderId}/cancel` | JWT | `OrderController#cancel` | `order.dto.request.CancelOrderRequest` `{reason?}` | `ApiResponse<OrderCancellationResponse>` `{order,refund:null}` |
| POST | `/api/v1/checkouts/{checkoutId}/cancel` | JWT | `OrderController#cancelCheckout` | `CancelOrderRequest` | `ApiResponse<CheckoutCancellationResponse>` |

## Refunds (read/history; no active gateway refund creation for new cancellations)

| Method | Path | Auth | Controller#method | Response |
|---|---|---|---|---|
| GET | `/api/v1/refunds` | JWT | `refund.controller.RefundController#history` | `ApiResponse<PageResponse<RefundResponse>>` |
| GET | `/api/v1/refunds/{refundId}` | JWT | `RefundController#get` | `ApiResponse<RefundResponse>` |
| GET | `/api/v1/orders/{orderId}/refunds` | JWT | `RefundController#listForOrder` | `ApiResponse<List<RefundResponse>>` |

## Restaurant operator (requires JWT + operator mapping)

| Method | Path | Auth | Controller#method | Request | Response |
|---|---|---|---|---|---|
| GET | `/api/v1/restaurants/{restaurantId}/orders` | JWT + `restaurant_operators` mapping | `restaurant.controller.RestaurantOrderController#list` | `RestaurantOrderSearchRequest` | `ApiResponse<PageResponse<RestaurantOrderSummaryResponse>>` |
| GET | `/api/v1/restaurants/{restaurantId}/orders/{orderId}` | JWT + operator | `RestaurantOrderController#detail` | - | `ApiResponse<OrderDetailResponse>` |
| POST | `/api/v1/restaurants/{restaurantId}/orders/{orderId}/accept` | JWT + operator | `RestaurantOrderController#accept` | - | `ApiResponse<OrderDetailResponse>` |
| POST | `/api/v1/restaurants/{restaurantId}/orders/{orderId}/reject` | JWT + operator | `RestaurantOrderController#reject` | `RejectOrderRequest` `{reason?}` | `ApiResponse<OrderDetailResponse>` |
| PATCH | `/api/v1/restaurants/{restaurantId}/orders/{orderId}/status` | JWT + operator | `RestaurantOrderController#updateStatus` | `UpdateOrderStatusRequest` `{status,note?}` | `ApiResponse<OrderDetailResponse>` |

## Security summary
- `security/SecurityConfig`: stateless JWT, CSRF disabled. Public: register/login/refresh, `/actuator/health/**`, and `/api/eval/token` only when enabled. All other `/api/**` authenticated.
- JWT filter: `security/JwtAuthenticationFilter` validates Bearer JWT via `JwtDecoder`; requires UUID `sub` and supported `roles` (`ROLE_CUSTOMER`, `ROLE_ADMIN`); invalid/missing => 401.
- User identity from JWT principal only (`CurrentUserService`).

