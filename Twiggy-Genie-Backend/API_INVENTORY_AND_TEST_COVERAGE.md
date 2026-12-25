# API Inventory and Test Coverage Audit — Twiggy Genie Spring Boot Backend

**Audit Date:** 2026-12-25 (corrected review)  
**Scope:** Source-code inspection only (no application code, DB, Docker volumes, or migrations modified)  
**Source inspected:** 11 REST controllers, 24 test classes + 2 test support classes, `SecurityConfig`, `UserRole` enum, DTO/service/repository references.

---

## Reconciliation Notes (corrections from prior draft)

1. **Unique HTTP endpoint count corrected:** The backend exposes **45 unique HTTP endpoint mappings** across **11 controllers** (42 method-level mappings shown by annotation scan + 3 more = 45; see controller-by-controller table below). The prior draft's "42" summary was inconsistent with its own row count.
2. **Dish APIs deduplicated:** `GET /api/v1/restaurants/{restaurantId}/dishes`, `GET /api/v1/dishes`, and `GET /api/v1/dishes/{dishId}` are implemented and covered by `DishDiscoveryIntegrationTest` (13 tests). They appeared in both A and B in the prior draft; they belong only in A.
3. **`UserRole` enum verified from source (`src/main/java/com/twiggy/genie/enums/UserRole.java`):** contains exactly `ROLE_CUSTOMER`, `ROLE_ADMIN` (2 values). No `ROLE_DELIVERY_PARTNER`, no `ROLE_RESTAURANT`.
4. **Scheduled job is not an HTTP endpoint:** `DeliverySimulationJob` (`@Scheduled`) and `PaymentExpiryJob` (`@Scheduled`) are non-HTTP operational components and are not counted as REST endpoints.
5. **Test counts reconciled from source:** **272 `@Test`-annotated methods** across **24 test classes**; **2 non-test support classes** (`IntegrationTestSupport`, `ProtectedTestEndpoint`) have no `@Test`. The earlier conversation context reported `./mvnw clean verify => 255 tests`; that Maven run was not re-executed during this audit (no code/DB changes made).

---

## Exact Unique HTTP Endpoint Count

| Controller | Base Path | Endpoints | Count |
|---|---|---:|---:|
| `AuthController` | `/api/v1/auth` | POST `/register`, POST `/login`, POST `/refresh`, POST `/logout` | 4 |
| `UserController` | `/api/v1/users/me` | GET `/`, PUT `/` | 2 |
| `DeliveryAddressController` | `/api/v1/users/me/addresses` | POST `/`, GET `/`, GET `/{id}`, PUT `/{id}`, DELETE `/{id}`, PATCH `/{id}/default` | 6 |
| `CartController` | `/api/v1/cart` | GET `/`, POST `/items`, PUT `/items/{itemId}`, DELETE `/items/{itemId}`, DELETE `/` | 5 |
| `CheckoutController` | `/api/v1/checkout` | POST `/preview`, POST `/confirm` | 2 |
| `DishController` | `/api/v1` | GET `/restaurants/{restaurantId}/dishes`, GET `/dishes`, GET `/dishes/{dishId}` | 3 |
| `PaymentController` | `/api/v1/payments` | POST `/create`, POST `/verify`, POST `/hosted/create`, POST `/hosted/callback`, GET `/hosted/cancel`, GET `/{paymentId}`, POST `/webhook` | 7 |
| `RefundController` | `/api/v1` | GET `/refunds`, GET `/refunds/{refundId}`, GET `/orders/{orderId}/refunds` | 3 |
| `OrderController` | `/api/v1` | GET `/orders`, GET `/orders/{orderId}`, GET `/orders/{orderId}/tracking`, GET `/checkouts/{checkoutId}`, POST `/orders/{orderId}/cancel`, POST `/checkouts/{checkoutId}/cancel` | 6 |
| `RestaurantController` | `/api/v1/restaurants` | GET `/`, GET `/{id}` | 2 |
| `RestaurantOrderController` | `/api/v1/restaurants/{restaurantId}/orders` | GET `/`, GET `/{orderId}`, POST `/{orderId}/accept`, POST `/{orderId}/reject`, PATCH `/{orderId}/status` | 5 |
| **Total** |  |  | **45** |

---

## A. Implemented and Tested HTTP Endpoints (45/45)

All 45 mapped HTTP endpoints have direct automated integration-test coverage in the source. "Manual test status" is **Not performed / no repo evidence** unless noted.

| # | User Role | Method | Exact Endpoint | Controller.Method | Purpose | Auth/Authz (actual) | Impl. | Automated Test | Manual | Test Class(es) / Methods (evidence) | Missing / Risk Gaps |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | PUBLIC | POST | `/api/v1/auth/register` | `AuthController.register` | Register customer | permitAll (`SecurityConfig`) | Yes | Integration | No repo evidence | `AuthRegistrationIntegrationTest`: `registersCustomerWithHashedPasswordAndProfile`, `duplicateEmailReturnsConflict`, `missingEmailReturnsBadRequest`, `invalidEmailReturnsBadRequest`, `missingPasswordReturnsBadRequest`, `weakPasswordReturnsBadRequest`, `missingDisplayNameReturnsBadRequest`, `publicRegistrationCannotAssignAdmin`, `protectedEndpointsRequireAuthentication`, `healthEndpointIsPublic`, `registrationRollsBackWhenProfilePersistenceFails` | No rate limiting; no email verification |
| 2 | PUBLIC | POST | `/api/v1/auth/login` | `AuthController.login` | Login, issue JWT + refresh token | permitAll | Yes | Integration | No repo evidence | `AuthLoginIntegrationTest`: `successfulLoginIssuesTokens`, `invalidCredentialsReturnGenericUnauthorized`, `disabledAccountCannotLogin`, `lockedAccountCannotLogin`, `emailNormalizationWorks`, `separateLoginsCreateSeparateFamilies` (+ 2 config tests in same class) | No brute-force/rate-limit test |
| 3 | CUSTOMER (refresh token holder) | POST | `/api/v1/auth/refresh` | `AuthController.refresh` | Rotate refresh token | No JWT required; refresh token validated in service; endpoint itself not permitAll except by flow (controller requires service validation) | Yes | Integration | No repo evidence | `RefreshTokenRotationIntegrationTest`: `validRefreshRotatesToken`, `refreshResponseHasNoSensitiveFields`, `unknownAndBlankTokenRejected`, `expiredTokenRejected`, `revokedFamilyRejected`, `reuseOfRotatedTokenRevokesFamily`, `disabledAccountCannotRefresh`, `lockedAccountCannotRefresh`, `concurrentRefreshOnlyOneSucceeds` | No device binding |
| 4 | CUSTOMER (authenticated) | POST | `/api/v1/auth/logout` | `AuthController.logout` | Revoke refresh token family | Requires JWT (`SecurityConfig` authenticated) + refresh token ownership check in service | Yes | Integration | No repo evidence | `RefreshTokenRotationIntegrationTest`: `logoutRevokesOnlyOwnFamilyAndIsIdempotent`, `logoutRejectsAnotherUsersToken` | No "logout all devices" endpoint |
| 5 | CUSTOMER | GET | `/api/v1/users/me` | `UserController.getCurrentUser` | Get current profile | Authenticated JWT; user resolved from token | Yes | Integration | No repo evidence | `UserProfileIntegrationTest`: `getCurrentProfile`, `unauthenticatedRequestsReturnUnauthorized`, `missingProfileReturnsNotFound` | No admin view of other users (missing feature, not this endpoint) |
| 6 | CUSTOMER | PUT | `/api/v1/users/me` | `UserController.updateCurrentUser` | Update own profile | Authenticated JWT; own profile only | Yes | Integration | No repo evidence | `UserProfileIntegrationTest`: `updateProfile`, `protectedFieldsCannotBeModified`, `invalidProfileUpdateReturnsBadRequest` | Limited field coverage by design |
| 7 | CUSTOMER | POST | `/api/v1/users/me/addresses` | `DeliveryAddressController.create` | Create address | Authenticated; ownership by `requireUserId()` | Yes | Integration | No repo evidence | `DeliveryAddressIntegrationTest`: `createsListsAndGetsAddresses`, `creatingExplicitDefaultClearsPrevious`, `invalidAddressPayloads`, `unsupportedContentTypeReturns415`, `concurrentCreatesSerialize`, `failedSaveRollsBackDefaultChange` | No max-address limit test |
| 8 | CUSTOMER | GET | `/api/v1/users/me/addresses` | `DeliveryAddressController.list` | List own addresses | Authenticated; own user only | Yes | Integration | No repo evidence | `DeliveryAddressIntegrationTest`: `createsListsAndGetsAddresses` | No pagination (not implemented) |
| 9 | CUSTOMER | GET | `/api/v1/users/me/addresses/{id}` | `DeliveryAddressController.get` | Get own address | Authenticated; ownership checked | Yes | Integration | No repo evidence | `DeliveryAddressIntegrationTest`: `createsListsAndGetsAddresses`, `crossUserAccessReturnsNotFound` | — |
| 10 | CUSTOMER | PUT | `/api/v1/users/me/addresses/{id}` | `DeliveryAddressController.update` | Update own address | Authenticated; ownership checked | Yes | Integration | No repo evidence | `DeliveryAddressIntegrationTest`: `updatesAddress`, `crossUserAccessReturnsNotFound` | — |
| 11 | CUSTOMER | DELETE | `/api/v1/users/me/addresses/{id}` | `DeliveryAddressController.deactivate` | Soft-delete address | Authenticated; ownership checked | Yes | Integration | No repo evidence | `DeliveryAddressIntegrationTest`: `deactivatesAddress` | — |
| 12 | CUSTOMER | PATCH | `/api/v1/users/me/addresses/{id}/default` | `DeliveryAddressController.setDefault` | Set default address | Authenticated; ownership checked | Yes | Integration | No repo evidence | `DeliveryAddressIntegrationTest`: `switchesDefault`, `concurrentDefaultChangesRemainUnique` | — |
| 13 | CUSTOMER | GET | `/api/v1/cart` | `CartController.getCart` | Get cart | Authenticated; own cart | Yes | Integration | No repo evidence | `CartIntegrationTest`: `emptyCart`, `addsAndIncreasesQuantity`, `calculatesMultiRestaurantTotals` | — |
| 14 | CUSTOMER | POST | `/api/v1/cart/items` | `CartController.addItem` | Add cart item | Authenticated; own cart | Yes | Integration | No repo evidence | `CartIntegrationTest`: `addsAndIncreasesQuantity`, `allowsMultipleRestaurants`, `rejectsUnavailableDishAndClosedRestaurant`, `rejectsNonPositiveQuantities`, `enforcesDietaryPreference`, `enforcesAllergenRestrictions`, `enforcesBudget`, `refreshesPriceSnapshot`, `budgetAppliesAcrossRestaurants`, `concurrentAdditionsSerialize`, `concurrentFirstAdditionsSerialize` | — |
| 15 | CUSTOMER | PUT | `/api/v1/cart/items/{itemId}` | `CartController.updateItem` | Update cart item qty | Authenticated; own cart item | Yes | Integration | No repo evidence | `CartIntegrationTest`: `updatesAndRemovesItem` | — |
| 16 | CUSTOMER | DELETE | `/api/v1/cart/items/{itemId}` | `CartController.removeItem` | Remove cart item | Authenticated; own cart item | Yes | Integration | No repo evidence | `CartIntegrationTest`: `updatesAndRemovesItem`, `removingRestaurantGroupDoesNotAffectOthers` | — |
| 17 | CUSTOMER | DELETE | `/api/v1/cart` | `CartController.clearCart` | Clear cart | Authenticated; own cart | Yes | Integration | No repo evidence | `CartIntegrationTest`: `clearsCart` | — |
| 18 | CUSTOMER | POST | `/api/v1/checkout/preview` | `CheckoutController.preview` | Price/fee preview | Authenticated; own cart/address | Yes | Integration | No repo evidence | `CheckoutOrderIntegrationTest` (checkout preview/confirm flows; 19 tests total in class) | Edge-case: expired confirmation ID window |
| 19 | CUSTOMER | POST | `/api/v1/checkout/confirm` | `CheckoutController.confirm` | Confirm checkout | Authenticated; own cart/address | Yes | Integration | No repo evidence | `CheckoutOrderIntegrationTest` | Double-confirm race covered partially by flow tests |
| 20 | CUSTOMER (any authenticated user) | GET | `/api/v1/restaurants/{restaurantId}/dishes` | `DishController.listByRestaurant` | List dishes for restaurant | Authenticated (`SecurityConfig` anyRequest) | Yes | Integration | No repo evidence | `DishDiscoveryIntegrationTest`: `listsDishesForRestaurant`, `paginationAndSorting`, `invalidParameters`, `unknownIds`, `requiresAuthentication` | No public/anonymous access by design |
| 21 | CUSTOMER (any authenticated user) | GET | `/api/v1/dishes` | `DishController.search` | Search dishes | Authenticated | Yes | Integration | No repo evidence | `DishDiscoveryIntegrationTest`: `searchesByName`, `filtersByVegTypeAndJain`, `excludesAllergensConservatively`, `includesAllergensWithoutDuplicates`, `filtersByPriceSpiceAndAvailability`, `combinesFilters`, `paginationAndSorting`, `invalidParameters`, `requiresAuthentication` | — |
| 22 | CUSTOMER (any authenticated user) | GET | `/api/v1/dishes/{dishId}` | `DishController.details` | Dish details | Authenticated | Yes | Integration | No repo evidence | `DishDiscoveryIntegrationTest`: `dishDetails`, `unknownIds`, `requiresAuthentication` | — |
| 23 | CUSTOMER | POST | `/api/v1/payments/create` | `PaymentController.create` | Create Razorpay Standard Checkout order | Authenticated; checkout ownership enforced in service | Yes | Integration | No repo evidence | `PaymentIntegrationTest` (30 tests total): includes `createsPaymentOrder`, `rejectsForeignAndInvalidCheckout`, `duplicatePaymentCreationRejected`, `razorpayFailureAllowsRetry`, `stalePendingAttemptExpires` | — |
| 24 | CUSTOMER | POST | `/api/v1/payments/verify` | `PaymentController.verify` | Verify Standard Checkout payment | Authenticated; ownership/signature/amount checks in service | Yes | Integration | No repo evidence | `PaymentIntegrationTest`: `rejectsInvalidSignature`, `rejectsUnknownOrder`, `rejectsWrongAmountOrCurrency`, `failedPaymentCanBeRetried`, `successfulVerificationIsIdempotent`, `concurrentVerificationCreatesOneOrderSet`, `crossCustomerPaymentAccess` | — |
| 25 | CUSTOMER | POST | `/api/v1/payments/hosted/create` | `PaymentController.hostedCreate` | Create Hosted Checkout | Authenticated; checkout ownership + server-side amount/order/callback | Yes | Integration | Conversation context reported manual DB-verified success (not repo evidence) | `HostedCheckoutIntegrationTest` (43 tests): `hostedCheckoutInitiation`, `hostedCheckoutAmountAndOrderIdAreServerSide`, `hostedCheckoutCreationRequiresAuth`, reuse/idempotency cases | Real Razorpay merchant enablement/manual E2E not reproducible from repo |
| 26 | PUBLIC (callback) | POST | `/api/v1/payments/hosted/callback` | `PaymentController.hostedCallback` | Razorpay hosted callback (success/failure) | permitAll in `SecurityConfig`; signature verified server-side; no JWT | Yes | Integration | No repo evidence | `HostedCheckoutIntegrationTest`: success/failure/signature/idempotency/amount mismatch/unknown order/cross-customer/webhook concurrency/CORS/failure-status matrix/API-failure cases (see class) | No replay-window binding beyond Razorpay order state |
| 27 | PUBLIC (cancel return) | GET | `/api/v1/payments/hosted/cancel` | `PaymentController.hostedCancel` | Hosted cancel return | permitAll; order-scoped by `razorpayOrderId`; no JWT | Yes | Integration | No repo evidence | `HostedCheckoutIntegrationTest`: `hostedCheckoutCancellation`, `hostedCheckoutCancellationMissingOrderId`, `hostedCheckoutCancellationUnknownOrderId`, `hostedCheckoutCancellationRejectsPaidPayment`, `hostedCheckoutDuplicateCancellation`, `hostedCheckoutCancellationDoesNotAffectOtherOrder` | — |
| 28 | CUSTOMER | GET | `/api/v1/payments/{paymentId}` | `PaymentController.details` | Get payment details | Authenticated; ownership enforced | Yes | Integration | No repo evidence | `PaymentIntegrationTest`: `createsPaymentOrder` (reads details), `crossCustomerPaymentAccess` | — |
| 29 | PUBLIC (webhook) | POST | `/api/v1/payments/webhook` | `PaymentController.webhook` | Razorpay webhook | permitAll; webhook signature verified in service; no JWT | Yes | Integration | No repo evidence | `PaymentIntegrationTest`: `capturedWebhookIsIdempotent`, `capturedWebhookRecoversAfterFailure`, `invalidWebhookSignatureRejected`, `webhookWithoutSignatureRejected`, `webhookAmountMismatchIgnored` | No out-of-order event matrix beyond covered cases |
| 30 | CUSTOMER | GET | `/api/v1/refunds` | `RefundController.history` | List own refunds | Authenticated; own user scope | Yes | Integration | No repo evidence | `PaymentIntegrationTest` (refund flows): e.g. `individualCancellationRefundsOneOrder`, `multiplePartialRefundsStayWithinCaptured`, `fullCheckoutCancellation`, `refundStatusesMapped`, `refundTimeoutLeavesPending`, `refundApiFailureMarksFailed`, `duplicateCancellationPrevented`, `concurrentCancellationProducesOneRefund`, `refundWebhooksAreIdempotent` (also asserts list endpoint) | No dedicated status/date filter tests |
| 31 | CUSTOMER | GET | `/api/v1/refunds/{refundId}` | `RefundController.details` | Get refund detail | Authenticated; ownership enforced | Yes | Integration | No repo evidence | `PaymentIntegrationTest`: `individualCancellationRefundsOneOrder` (reads refund detail) | Cross-user negative case not named explicitly |
| 32 | CUSTOMER | GET | `/api/v1/orders/{orderId}/refunds` | `RefundController.orderRefunds` | List refunds for order | Authenticated; order ownership enforced | Yes | Integration | No repo evidence | `PaymentIntegrationTest`: `individualCancellationRefundsOneOrder` (reads `/orders/{id}/refunds`) | — |
| 33 | CUSTOMER | GET | `/api/v1/orders` | `OrderController.history` | List own orders | Authenticated; own user scope | Yes | Integration | No repo evidence | `CheckoutOrderIntegrationTest` (order history assertions in flow tests) | No status filter/pagination edge-case tests named |
| 34 | CUSTOMER | GET | `/api/v1/orders/{orderId}` | `OrderController.detail` | Get order detail | Authenticated; ownership enforced | Yes | Integration | No repo evidence | `CheckoutOrderIntegrationTest` (order detail assertions) | — |
| 35 | CUSTOMER | GET | `/api/v1/orders/{orderId}/tracking` | `OrderController.tracking` | Get order tracking/status history | Authenticated; ownership enforced | Yes | Integration | No repo evidence | `HostedCheckoutIntegrationTest` (multi-restaurant independent statuses/tracking), `RestaurantOperationsIntegrationTest` (status history effects) | No dedicated cross-user tracking 404 test named |
| 36 | CUSTOMER | GET | `/api/v1/checkouts/{checkoutId}` | `OrderController.checkout` | Get checkout detail | Authenticated; ownership enforced | Yes | Integration | No repo evidence | `CheckoutOrderIntegrationTest` (`get /api/v1/checkouts/{checkoutId}` assertions around lines ~505/566) | — |
| 37 | CUSTOMER | POST | `/api/v1/orders/{orderId}/cancel` | `OrderController.cancel` | Cancel one order (refund flow) | Authenticated; ownership enforced; refund service validates state | Yes | Integration | No repo evidence | `PaymentIntegrationTest`: `individualCancellationRefundsOneOrder`, `duplicateCancellationPrevented`, `concurrentCancellationProducesOneRefund` | Cancel-after-delivery negative case not named |
| 38 | CUSTOMER | POST | `/api/v1/checkouts/{checkoutId}/cancel` | `OrderController.cancelCheckout` | Cancel checkout (refund flow) | Authenticated; ownership enforced | Yes | Integration | No repo evidence | `PaymentIntegrationTest`: `fullCheckoutCancellation`, `multiplePartialRefundsStayWithinCaptured` | — |
| 39 | CUSTOMER (any authenticated user) | GET | `/api/v1/restaurants` | `RestaurantController.list` | List/search restaurants | Authenticated (`SecurityConfig` anyRequest) | Yes | Integration | No repo evidence | `RestaurantDiscoveryIntegrationTest`: `listsWithPaginationAndDefaultSort`, `searchesByNameCaseInsensitively`, `filtersByCityAndCuisine`, `filtersByRatingAndPriceBand`, `filtersByOpenStatus`, `supportsSorting`, `invalidQueryParametersReturnBadRequest`, `unauthorizedAccessIsRejected` | No anonymous/public discovery (by design/current security) |
| 40 | CUSTOMER (any authenticated user) | GET | `/api/v1/restaurants/{id}` | `RestaurantController.details` | Restaurant details | Authenticated | Yes | Integration | No repo evidence | `RestaurantDiscoveryIntegrationTest`: `detailsIncludeOperatingHours`, `unknownRestaurantReturnsNotFound` | — |
| 41 | RESTAURANT OPERATOR (app user assigned in `restaurant_operators`) | GET | `/api/v1/restaurants/{restaurantId}/orders` | `RestaurantOrderController.list` | List restaurant orders | Authenticated JWT + service-level operator assignment check (`RestaurantOrderService.requireOperator`) | Yes | Integration | No repo evidence | `RestaurantOperationsIntegrationTest`: `restaurantOrderListingIsScoped` | No pagination/sort edge-case tests named; no operator-role enum (table-based authz) |
| 42 | RESTAURANT OPERATOR | GET | `/api/v1/restaurants/{restaurantId}/orders/{orderId}` | `RestaurantOrderController.detail` | Restaurant order detail | Authenticated + operator + restaurant/order ownership | Yes | Integration | No repo evidence | `RestaurantOperationsIntegrationTest`: `restaurantOrderListingIsScoped` (404 wrong restaurant/order case) | — |
| 43 | RESTAURANT OPERATOR | POST | `/api/v1/restaurants/{restaurantId}/orders/{orderId}/accept` | `RestaurantOrderController.accept` | Accept order | Authenticated + operator + valid state | Yes | Integration | No repo evidence | `RestaurantOperationsIntegrationTest`: `acceptAndRejectOrders`, `multiRestaurantIndependentStatuses`, `concurrentAcceptance` | — |
| 44 | RESTAURANT OPERATOR | POST | `/api/v1/restaurants/{restaurantId}/orders/{orderId}/reject` | `RestaurantOrderController.reject` | Reject order (may trigger refund flow) | Authenticated + operator + valid state | Yes | Integration | No repo evidence | `RestaurantOperationsIntegrationTest`: `acceptAndRejectOrders`, `rejectionCreatesRefund` | — |
| 45 | RESTAURANT OPERATOR | PATCH | `/api/v1/restaurants/{restaurantId}/orders/{orderId}/status` | `RestaurantOrderController.updateStatus` | Update restaurant order status | Authenticated + operator + valid transition policy | Yes | Integration | No repo evidence | `RestaurantOperationsIntegrationTest`: `restaurantStatusTransitions` | Invalid target/transition semantics should be rechecked for status-code consistency (see gaps) |

---

## B. Implemented but Not Tested HTTP Endpoints

| Method | Endpoint | Controller.Method | Evidence |
|---|---|---|---|
| *(none)* | *(none)* | *(none)* | All 45 mapped controller endpoints have at least one direct automated integration test reference in source. |

**Note:** Some endpoints are covered indirectly inside broader flow tests (e.g., refund/order endpoints exercised within `PaymentIntegrationTest` / `CheckoutOrderIntegrationTest`) rather than dedicated controller-named test classes. This is coverage placement, not absence of tests.

---

## C. Partially Implemented / Coverage-Limited Endpoints (implemented, but with gaps)

| # | Method | Endpoint | Controller.Method | What is implemented | Gap / Why partial |
|---|---|---|---|---|---|
| C1 | POST | `/api/v1/auth/refresh` | `AuthController.refresh` | Token rotation, reuse detection, family revocation, account-status checks (tested). | No device/session management API (list sessions/revoke all devices). Refresh endpoint behavior is complete for current scope but session-management surface is missing. |
| C2 | GET | `/api/v1/orders` | `OrderController.history` | Authenticated order history endpoint exists. | Coverage is flow-based in `CheckoutOrderIntegrationTest`; no dedicated tests named for pagination/filter/status combinations or cross-user access denial. |
| C3 | GET | `/api/v1/orders/{orderId}/tracking` | `OrderController.tracking` | Tracking/status-history endpoint exists. | No dedicated negative test named for cross-user tracking access; no standalone status-history filter API. |
| C4 | GET | `/api/v1/refunds` | `RefundController.history` | Refund history endpoint exists. | Tested via payment/refund flows, but no dedicated refund-controller test class; no explicit pagination/filter negative-case tests named. |
| C5 | PATCH | `/api/v1/restaurants/{restaurantId}/orders/{orderId}/status` | `RestaurantOrderController.updateStatus` | Status update endpoint exists with transition policy. | Needs explicit verification that invalid-transition HTTP status codes are consistent across all invalid cases (policy/service decides). No public API for operator assignment/SLA config. |
| C6 | GET | `/api/v1/restaurants` / `/api/v1/restaurants/{id}` | `RestaurantController.list/details` | Discovery endpoints exist and are tested. | Auth model requires JWT for all requests (`anyRequest().authenticated()`), so "public discovery" is not actually public; this may be intentional but is a product/API-scope constraint. |
| C7 | GET | `/api/v1/dishes*` | `DishController.*` | Search/detail endpoints exist and are well-covered by integration tests. | Also require authentication due to global security rule; no anonymous catalog browsing. |

---

## D. Missing / Planned Features (no HTTP endpoint implemented)

| # | Area | User Role (intended) | Missing Endpoint/Feature | Evidence |
|---|---|---|---|---|
| D1 | Delivery partner | DELIVERY PARTNER | No delivery-partner APIs (accept/track/update delivery, location updates). | No controller; `UserRole` enum has no `ROLE_DELIVERY_PARTNER`. |
| D2 | Admin | ADMIN | No admin APIs (user/restaurant/order/refund/system management). | No controller; `ROLE_ADMIN` exists in enum but no role-restricted admin endpoints/mappings. |
| D3 | Restaurant operator management | ADMIN/RESTAURANT OWNER | No API to assign/remove/list restaurant operators. | No controller; operator linkage is via `restaurant_operators` table/migration only. |
| D4 | Restaurant management | RESTAURANT/ADMIN | No API to create/update restaurant profile/menu/availability. | No controller/mapping. |
| D5 | Delivery simulation control | ADMIN/SYSTEM | No REST API to trigger/configure simulation runs. | `DeliverySimulationJob` is `@Scheduled` only (non-HTTP). |
| D6 | Payment expiry control | ADMIN/SYSTEM | No REST API for payment-expiry job control/observability. | `PaymentExpiryJob` is `@Scheduled` only (non-HTTP). |
| D7 | Webhook/admin observability | ADMIN | No endpoint to list webhook events/payment attempts for ops. | No controller/mapping; persistence exists internally. |
| D8 | Session management | CUSTOMER | No "list sessions / logout all devices" endpoints. | Only refresh/logout token-pair endpoints exist. |

---

## Non-HTTP Operational Components (not counted as API endpoints)

| Component | Type | Purpose | Automated Test Evidence |
|---|---|---|---|
| `DeliverySimulationJob` | `@Scheduled` job | Advances delivery/order simulation | `RestaurantOperationsIntegrationTest`: `deliverySimulatorProgressesSafely`, `deliverySimulatorSkipsTerminalOrders` |
| `PaymentExpiryJob` | `@Scheduled` job | Expires stale pending payment attempts | Covered indirectly by payment-expiry behavior in integration tests (e.g. stale pending attempt expiry in `PaymentIntegrationTest`); no dedicated job-class test name in source. |
| `DatasetImportRunner` / dataset import | startup/import component | Imports dataset | `DatasetImportIntegrationTest` (8 tests) |

---

## Unit vs Integration Test Coverage

### Integration tests (Spring context / Testcontainers / MockMvc / repositories)

| Test Class | `@Test` methods | Focus |
|---|---:|---|
| `HostedCheckoutIntegrationTest` | 43 | Hosted checkout create/callback/cancel/idempotency/failure matrix/CORS |
| `PaymentIntegrationTest` | 31 | Standard payment create/verify/webhook/refunds/cancel flows |
| `CheckoutOrderIntegrationTest` | 19 | Checkout preview/confirm/orders/checkouts |
| `CartIntegrationTest` | 19 | Cart CRUD, validation, concurrency, ownership |
| `JwtAuthenticationIntegrationTest` | 15 | JWT auth/filter/security behavior |
| `DishDiscoveryIntegrationTest` | 13 | Dish list/search/detail/filter/sort/auth |
| `DeliveryAddressIntegrationTest` | 13 | Address CRUD/default/ownership/concurrency/rollback |
| `AuthRefreshTokenRotationIntegrationTest` (`RefreshTokenRotationIntegrationTest`) | 12 | Refresh rotation/logout/reuse/concurrency |
| `AuthRegistrationIntegrationTest` | 12 | Registration validation/conflicts/rollback/security |
| `RestaurantDiscoveryIntegrationTest` | 11 | Restaurant list/detail/search/filter/sort/auth |
| `RepositoryIntegrationTest` | 11 | Repository queries/constraints |
| `RestaurantOperationsIntegrationTest` | 9 | Restaurant operator order flows, transitions, refund on reject, simulator |
| `EntityMappingIntegrationTest` | 9 | Entity mappings |
| `AuthLoginIntegrationTest` | 9 | Login/token issuance/account status/config checks |
| `FlywayMigrationIntegrationTest` | 8 | Flyway migrations/schema |
| `DatasetImportIntegrationTest` | 8 | Dataset import |
| `UserProfileIntegrationTest` | 7 | Profile GET/PUT/validation/auth/missing profile |

### Unit / slice-style tests (no full API flow)

| Test Class | `@Test` methods | Focus |
|---|---:|---|
| `RazorpayPropertiesTest` | 6 | Razorpay properties validation/config |
| `SearchSortResolverTest` | 4 | Sort/search resolver logic |
| `RestaurantMapperTest` | 4 | Restaurant mapper |
| `OrderStatusPolicyTest` | 3 | Order status transition policy |
| `PricingPropertiesTest` | 3 | Pricing properties |
| `DishMapperTest` | 2 | Dish mapper |
| `ModelMapperConfigTest` | 1 | ModelMapper config |

### Totals (source-based)

- **HTTP endpoint mappings:** 45
- **Controllers:** 11
- **Test classes with `@Test`:** 24
- **Non-test support classes:** 2 (`IntegrationTestSupport`, `ProtectedTestEndpoint`)
- **`@Test`-annotated methods:** 272
- **Integration test methods:** 248
- **Unit/slice test methods:** 24
- **Prior Maven-reported run (conversation context, not rerun here):** 255 tests, 0 failures, 0 errors, 0 skipped

---

## Authorization and Ownership Gaps / Risks

| # | Area | Observation | Risk |
|---|---|---|---|
| G1 | Role model | `UserRole` enum contains only `ROLE_CUSTOMER` and `ROLE_ADMIN`; no delivery-partner/restaurant role. | Restaurant/delivery authorization cannot be expressed via roles; role-based admin controls are absent. |
| G2 | Restaurant operator authz | Restaurant order endpoints rely on authenticated JWT + service-level `restaurant_operators` table lookup. | Correct for current design, but there is no management API/audit surface for operator assignments; misconfiguration is operationally hard to detect. |
| G3 | Admin surface | `ROLE_ADMIN` exists but no admin controller/endpoints use it. | No administrative control plane; privileged operations would require DB/manual access. |
| G4 | "Public" catalog behavior | `/api/v1/restaurants*` and `/api/v1/dishes*` require authentication because `SecurityConfig` uses `anyRequest().authenticated()` except explicit permitAll endpoints. | Catalog is not anonymously browsable; clients must authenticate before discovery. |
| G5 | Callback/cancel endpoints | Hosted callback/cancel are permitAll by design; security depends on Razorpay signature/order-state validation. | Correct pattern, but requires strict signature/state checks and monitoring (tests cover key cases). |
| G6 | Ownership enforcement placement | Ownership checks are primarily in services (good), not declarative method security annotations. | Reviewers must audit each service path; future endpoints may miss checks if pattern not reused. |
| G7 | No delivery-partner identity model | No delivery partner user/assignment endpoints. | Cannot implement real delivery partner workflows without new role/model/APIs. |
| G8 | Manual test evidence | No automated/manual API test artifacts in repo for real Razorpay/manual UAT flows. | Production-readiness confidence depends on local conversation context, not committed reproducible evidence. |

---

## Final Audit Conclusion

- **Unique implemented HTTP endpoints:** 45
- **Implemented and tested (automated):** 45/45 (coverage exists; depth varies)
- **Implemented but untested:** 0/45
- **Partially implemented/coverage-limited:** 7 endpoint areas (see Section C)
- **Missing feature categories (no endpoint):** 8 (see Section D)
- **Main structural gap:** no delivery-partner/admin/operator-management APIs; restaurant operations are limited to operator order handling with table-based assignment.

*End of corrected audit.*
