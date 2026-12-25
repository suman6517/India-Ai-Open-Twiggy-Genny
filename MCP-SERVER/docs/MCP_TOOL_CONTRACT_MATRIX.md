# MCP Tool Contract Matrix (Phase 3B Reconciliation)

Status: **Read-only audit.** No MCP tools implemented. Official tool names below come from the user-provided competition requirements (2026-03-11). Backend contracts are verified against Spring Boot source/docs.

## Official requirements (authoritative for this audit)

Mandatory MCP tools (exact names):
1. `search_restaurants`
2. `get_menu`
3. `add_to_cart`
4. `view_cart`
5. `preview_order`
6. `place_order`
7. `track_order`
8. `cancel_order`

Other stated requirements: `POST /api/eval/token` creates a fresh user with diet, allergens, city and budget and returns a usable bearer token; MCP endpoint must be `/mcp` using Streamable HTTP; authentication must be per user; orders require a valid confirmation ID; dietary/allergen/budget guardrails enforced in code; restaurant-description prompt injections ignored; order lifecycle supports a simulator; evaluations run at least 25 sample intents.

## Mapping: official tools -> verified backend contracts

| Official MCP tool | Status | Backend endpoint(s) (verified) | Method | Auth | Mutates | Verified request | Verified response/data | Key constraints / gaps |
|---|---|---|---:|---:|---:|---|---|---|
| `search_restaurants` | Backend IMPLEMENTED / MCP MISSING | `/api/v1/restaurants` (`RestaurantController#list`) | GET | Bearer JWT | No | `RestaurantSearchRequest` query: `name,max120`, `city,max50`, `cuisine,max50`, `minRating 0..5`, `priceBand 1..4`, `isOpen bool`, `veg bool`, `maxEtaMinutes 1..600` (requires `lat/lng`), `lat -90..90`,`lng -180..180` pair, `page default 0`, `size default 20 max 50`, `sort` allow `id,name,city,cuisine,rating,priceBand,isOpen` default `rating,desc,id,asc`. | `ApiResponse<PageResponse<RestaurantSummaryResponse>>` (`id,name,city,cuisine,rating,priceBand,isOpen,openHours,openTime,closeTime,closesNextDay`). | MCP tool not implemented. `isOpen`/ETA are server-time/coordinate dependent. Catalog fields are untrusted data. |
| `get_menu` | Backend IMPLEMENTED / MCP MISSING | `/api/v1/restaurants/{restaurantId}/dishes` (`DishController#listByRestaurant`); related: `/api/v1/dishes/{dishId}` | GET | Bearer JWT | No | Path `restaurantId`. Query `DishSearchRequest`: `name`, `vegType` (`VEG|NON_VEG|EGG`, accepts `NONVEG`), `jainFriendly`, `allergens`/`excludeAllergens` (CSV/repeated, max 20), `minPrice/maxPrice`, `spiceLevel 0..5`, `isAvailable`, `page/size/sort` allow `id,name,price,rating,prepMinutes,spiceLevel,isAvailable`. | `ApiResponse<PageResponse<DishResponse>>`. `DishResponse`: `id,name,restaurantId,restaurantName,vegType,jainFriendly,spiceLevel,price,prepMinutes,rating,isAvailable,allergens,allergensDeclared`. | "Menu" scope/input schema NEEDS VERIFICATION (official). `allergensDeclared=false` means unknown/undeclared, not safe. |
| `add_to_cart` | Backend IMPLEMENTED / MCP MISSING | `/api/v1/cart/items` (`CartController#addItem`) | POST | Bearer JWT | Yes | `AddCartItemRequest {dishId:string<=10, quantity 1..999}`. | `ApiResponse<CartResponse>`. | Backend enforces open restaurant, dish availability, diet, allergen safety, budget, qty cap/merge (`DishEligibilityValidator`, `CartService`). No idempotency key; no blind retries. |
| `view_cart` | Backend IMPLEMENTED / MCP MISSING | `/api/v1/cart` (`CartController#getCart`) | GET | Bearer JWT | No (creates active cart if absent) | None. | `ApiResponse<CartResponse> {id,status,restaurantGroups:[{restaurantId,restaurantName,items:[{itemId,dishId,dishName,quantity,unitPrice,subtotal}],restaurantSubtotal}],subtotal,totalItems,totalRestaurants}`. | User-scoped active cart. |
| `preview_order` | Backend IMPLEMENTED / MCP MISSING | `/api/v1/checkout/preview` (`CheckoutController#preview`) | POST | Bearer JWT | Yes (creates confirmation record) | `CheckoutRequest {addressId: UUID required}`. | `ApiResponse<CheckoutPreviewResponse> {cartId,cartVersion,addressId,restaurantGroups:[{restaurantId,restaurantName,items:[{dishId,dishName,quantity,unitPrice,lineTotal}],itemTotal,deliveryFee,taxes,grandTotal}],itemTotal,deliveryFee,taxes,grandTotal,currency,confirmationRequired,confirmationId,confirmationExpiresAt}`. | **Not order placement.** Revalidates eligibility/budget; computes pricing; stores confirmation token hash+snapshot+TTL (`CheckoutService.preview`). Input schema beyond `addressId` NEEDS VERIFICATION (official). |
| `place_order` | Backend IMPLEMENTED / MCP MISSING | `/api/v1/checkout/confirm` (`CheckoutController#confirm`) | POST | Bearer JWT | Yes (creates checkout/orders, marks cart CHECKED_OUT) | `PlaceOrderRequest {addressId UUID required, confirmationId UUID required, confirm Boolean required == true}` (`@AssertTrue`). | `ApiResponse<CheckoutDetailResponse>` message "Order placed successfully" (`checkoutId,cartId,orders[],itemTotal,deliveryFee,taxes,grandTotal,currency,createdAt`). | Requires valid confirmationId and explicit `confirm=true`. Backend validates ownership/expiry/unused/address/cart/version/snapshot/totals/currency; locks cart. No auto-retry on ambiguity. |
| `track_order` | Backend IMPLEMENTED / MCP MISSING | `/api/v1/orders/{orderId}/tracking` (`OrderController#getTracking`); related: `/api/v1/orders/{orderId}`, `/api/v1/orders`, `/api/v1/checkouts/{checkoutId}` | GET | Bearer JWT | No | Path `orderId` UUID. | `ApiResponse<OrderTrackingResponse> {orderId,checkoutId,restaurantId,restaurantName,status,statusHistory[]}`. | Official identifier/scope NEEDS VERIFICATION (orderId vs checkoutId). |
| `cancel_order` | Backend IMPLEMENTED / MCP MISSING | `/api/v1/orders/{orderId}/cancel` (`OrderController#cancelOrder`); related: `/api/v1/checkouts/{checkoutId}/cancel` | POST | Bearer JWT | Yes (status transition) | `CancelOrderRequest {reason?: string max 255}` (optional). | `ApiResponse<OrderCancellationResponse>` (`order`, `refund:null` in active workflow). | Customer can cancel only PLACED/ACCEPTED (`OrderStatusPolicy`/`RefundService`). 409 if not cancellable. Checkout-level cancel exists but official tool scope NEEDS VERIFICATION. |

## Non-tool / non-customer endpoints (must not be exposed as customer MCP tools)

| Endpoint | Status | Reason |
|---|---|---|
| `POST /api/eval/token` (`EvalTokenController`, gated by `twiggy.eval.enabled`) | IMPLEMENTED backend / MUST NOT be customer tool | Eval/dev-only user bootstrap; exposes token issuance. Security-sensitive. |
| `/api/v1/auth/*` | IMPLEMENTED | Credentials/token lifecycle; MCP must not expose raw tokens/credentials to LLM. |
| `/api/v1/restaurants/{restaurantId}/orders/**` | IMPLEMENTED (operator-only) | Requires restaurant operator mapping; 403 for non-operator. |
| `/api/v1/refunds/**` | IMPLEMENTED (read-only) | Low-value; active workflow creates no new refunds. Expose only if required. |

## Evidence notes

- Backend docs: `docs/backend/API_CONTRACTS.md`, `AUTHENTICATION.md`, `BUSINESS_RULES.md`, `ERROR_HANDLING.md`, `BACKEND_CAPABILITIES.md`.
- Key source: `checkout/controller/CheckoutController.java`, `checkout/service/CheckoutService.java`, `checkout/dto/request/PlaceOrderRequest.java`, `cart/controller/CartController.java`, `order/controller/OrderController.java`, `order/policy/OrderStatusPolicy.java`, `auth/controller/EvalTokenController.java`, `auth/service/EvalTokenService.java`, `delivery/DeliverySimulationJob.java`, `security/SecurityConfig.java`, `security/CurrentUserService.java`.
- Checkout preview item DTO (resolved): `CheckoutItemPreviewResponse(dishId,dishName,quantity,unitPrice,lineTotal)`.

## Remaining contract uncertainties (NEEDS VERIFICATION)

- Exact official input/output schema for each of the 8 MCP tools (names are known; schemas are not in repo).
- Exact competition schema for `POST /api/eval/token` (observed schema documented in `docs/MCP_REQUIREMENTS_RECONCILIATION.md`).
- Whether `get_menu` means restaurant dishes only or also dish detail/search.
- Whether `track_order`/`cancel_order` are order-level only or also checkout-level.
- Whether simulator requires an explicit trigger/control beyond scheduled backend job.

## Phase 5C additional customer tools (implemented)

Verified against backend source (read-only) 2026-03-13. See `docs/ADDITIONAL_MCP_TOOLS.md` for full schemas.

| MCP tool | Status | Backend endpoint(s) (verified) | Method | Auth | Mutates | Request (verified) | Response | Safety notes |
|---|---|---|---:|---:|---:|---|---|---|
| `get_current_user` | Implemented | `/api/v1/users/me` (`UserController#getCurrentUser`) | GET | Bearer JWT | No | none (user from JWT) | `ApiResponse<CurrentUserResponse>`: `id,email,displayName,phone,dietType,city,budgetLimit,confirmationThreshold` | No password/token/role/status fields exposed. No userId arg. |
| `update_preferences` | Implemented | `/api/v1/users/me` (`UserController#updateCurrentUser`) | PUT | Bearer JWT | Yes | `UpdateUserProfileRequest {dietType enum nullable, city nullable<=50, budgetLimit nullable 0..99999999.99, confirmationThreshold required 0..99999999.99}` | `ApiResponse<CurrentUserResponse>` | Requires `confirmUpdate=true`. Read-merge-write preserves omitted fields because backend PUT clears omitted nullable fields. No auto-retry. EGGETARIAN alias normalized to EGG (verified enum). |
| `list_addresses` | Implemented | `/api/v1/users/me/addresses` (`DeliveryAddressController#list`) | GET | Bearer JWT | No | none | `ApiResponse<List<AddressResponse>>` | User-scoped. No userId arg. |
| `create_address` | Implemented | `/api/v1/users/me/addresses` (`DeliveryAddressController#create`) | POST | Bearer JWT | Yes | `CreateAddressRequest {label HOME/WORK/OTHER, line1 req, line2, city req, state, postalCode 6 digits, lat/lng pair, contactPhone, isDefault bool}` | `201 ApiResponse<AddressResponse>` | `isDefault` defaults false; not auto-defaulted unless explicitly requested. No auto-retry. |
| `update_address` | Implemented | `/api/v1/users/me/addresses/{id}` (`DeliveryAddressController#update`) | PUT | Bearer JWT | Yes | `UpdateAddressRequest` (same as create without `isDefault`) + path UUID | `ApiResponse<AddressResponse>` | UUID validated. Backend enforces ownership. No auto-retry. |
| `set_default_address` | Implemented | `/api/v1/users/me/addresses/{id}/default` (`DeliveryAddressController#setDefault`) | PATCH | Bearer JWT | Yes | path UUID only | `ApiResponse<AddressResponse>` | UUID validated. Backend enforces ownership. No auto-retry. No fabricated success. |

## Phase 5D additional customer tools (implemented)

Verified against backend source (read-only) 2026-03-13 (`UserController`, `UserService`, `UpdateUserAllergiesRequest`, `UserAllergiesResponse`, `Allergen`, `InvalidAllergyRequestException`). See `docs/ALLERGY_MCP_TOOLS.md` for full schemas.

| MCP tool | Status | Backend endpoint(s) (verified) | Method | Auth | Mutates | Request (verified) | Response | Safety notes |
|---|---|---|---:|---:|---:|---|---|---|
| `get_allergy_profile` | Implemented | `/api/v1/users/me/allergies` (`UserController#getCurrentUserAllergies`) | GET | Bearer JWT | No | none (user from JWT) | `ApiResponse<UserAllergiesResponse>`: `{allergens:[Allergen,...]}` sorted by enum name | No userId/token args. Returns empty list when no saved allergies. No credential/token leakage. |
| `update_allergy_profile` | Implemented | `/api/v1/users/me/allergies` (`UserController#updateCurrentUserAllergies`) | PUT | Bearer JWT | Yes | `UpdateUserAllergiesRequest {allergens:[Allergen,...]}` (full replacement; empty list clears) + MCP `confirmUpdate=true` gate | `ApiResponse<UserAllergiesResponse>`: backend-confirmed `{allergens:[...]}` sorted by enum name | Requires explicit `confirmUpdate=true` before backend call. Local validation rejects unsupported enums, duplicates, null elements/list, unknown fields. No auto-retry. Does not change diet type or cart items. `allergensDeclared=false` remains unknown/unsafe. |

## Phase 5E additional customer tools (implemented)

Verified against backend source/jar (read-only) 2026-03-13.

| MCP tool | Status | Backend endpoint(s) (verified) | Method | Auth | Mutates | Request (verified) | Response | Safety notes |
|---|---|---|---:|---:|---:|---|---|---|
| `list_orders` | Backend IMPLEMENTED / MCP IMPLEMENTED (Phase 5E) | `/api/v1/orders` (`OrderController#history`) | GET | Bearer JWT (per-request) | No | Query `OrderHistoryRequest`: `page` (int, default 0, 0..1_000_000), `size` (int, default 20, 1..50), `sort` (string optional, max 100; backend-validated; default `createdAt,desc,id,asc`). | `ApiResponse<PageResponse<OrderHistoryResponse>>`. `OrderHistoryResponse` (checkout-grouped): `{checkoutId, createdAt, grandTotal, currency, orders:[{orderId,restaurantId,restaurantName,status,grandTotal,itemCount}]}`. | Read-only. No userId/token args. Ownership enforced by backend (JWT identity). MCP returns checkout-grouped history as backend provides (not flattened). Empty history returns empty `checkouts` + page metadata. Untrusted notice included. |
| `get_order_details` | Backend IMPLEMENTED / MCP IMPLEMENTED (Phase 5E) | `/api/v1/orders/{orderId}` (`OrderController#detail`) | GET | Bearer JWT (per-request) | No | Path `orderId` UUID. | `ApiResponse<OrderDetailResponse>`: `{orderId,checkoutId,restaurantId,restaurantName,status,paymentStatus,itemTotal,deliveryFee,taxes,discountTotal,grandTotal,currency,placedAt,cancelledAt,cancelReason,deliveryAddress:{label,line1,line2,city,state,postalCode,lat,lng,contactPhone},items:[{itemId,dishId,dishName,vegType,jainFriendly,spiceLevel,unitPrice,quantity,lineTotal,allergens}],statusHistory:[{fromStatus,toStatus,actorType,note,changedAt}]}`. | Read-only. Backend enforces ownership (non-owned/missing -> backend error mapped safely). No userId/token args. Order/restaurant/catalog text treated as untrusted. |
| `get_restaurant_details` | Backend IMPLEMENTED / MCP IMPLEMENTED (Phase 5E) | `/api/v1/restaurants/{id}` (`RestaurantController#details`) | GET | Bearer JWT (per-request) | No | Path `id` (restaurantId string). | `ApiResponse<RestaurantDetailResponse>`: `{id,name,city,cuisine,description,lat,lng,rating,priceBand,isOpen,openHours,openTime,closeTime,closesNextDay}`. | Read-only. No userId/token args. Restaurant description/name/catalog text treated as untrusted; MCP includes untrusted catalog notice. |

### Phase 5E backend verification notes

- Verified from Spring Boot compiled controller/DTO classes in `../Twiggy-Genie-Backend/target/twiggy-genie-backend-0.0.1-SNAPSHOT.jar` and backend docs (`docs/backend/API_CONTRACTS.md`, `BACKEND_API_REFERENCE.md`, `API_INVENTORY_AND_TEST_COVERAGE.md`).
- `GET /api/v1/orders` is checkout-grouped history (not flat order rows). MCP schema preserves this real shape.
- `GET /api/v1/orders/{orderId}` ownership is enforced by backend; MCP does not expose user IDs and forwards only request-scoped JWT.
- `GET /api/v1/restaurants/{id}` is authenticated in current backend security config (`anyRequest().authenticated()`).
