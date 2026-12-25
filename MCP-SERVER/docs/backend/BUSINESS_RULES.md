# Business Rules

Verified against service/policy/config source in `../Twiggy-Genie-Backend`.

## Dietary Restrictions

Source: `src/main/java/com/twiggy/genie/cart/service/DishEligibilityValidator.java`, `src/main/java/com/twiggy/genie/enums/DietType.java`, `VegType.java`.

- User diet preference is stored on profile (`dietType`: `VEG|NONVEG|EGG|JAIN`, nullable).
- Diet is enforced when adding/updating cart items and during checkout calculation (same validator).
- Rules:
  - `VEG`: only dishes with `vegType == VEG` allowed.
  - `NONVEG`: no veg-type restriction.
  - `EGG`: `VEG` or `EGG` dishes allowed; `NONVEG` not allowed.
  - `JAIN`: only `VEG` dishes with `jainFriendly == true` allowed.
  - `null` diet: no dietary restriction.
- Violation: `CartBusinessException` (HTTP 409) with message like `Dish does not match your saved dietary preference <DIET>`.

## Allergen Handling

Source: `DishEligibilityValidator.java`, `DishService.java`, `DishRepository.java`, `DishSearchRequest.java`, `EvalTokenService.java`, `AppUser`.

- Supported allergens (enum): `DAIRY(dairy)`, `GLUTEN(gluten)`, `SOY(soy)`, `PEANUT(peanut)`, `TREE_NUT(tree_nut)`, `EGG(egg)`, `SHELLFISH(shellfish)`.
- User allergens are stored on `AppUser` (`user_allergens` table) and are set by eval-token creation; no `/users/me` endpoint currently updates allergens and `/users/me` response does not expose allergens.
- Cart/checkout eligibility:
  - If user has no saved allergens: no allergen block.
  - If user has allergens and dish has no declared allergens: blocked with `Dish allergen information is unavailable and cannot be considered safe` (empty means undeclared/unknown, not safe).
  - If dish has declared allergens: block when any declared allergen conflicts with user allergens; message lists conflicting allergen db values.
  - Declared allergens may be partial; non-conflict is not a completeness/safety guarantee.
- Dish search allergen filters (`DishService`/`DishRepository`):
  - `allergens` (include): dish must have at least one matching declared allergen.
  - `excludeAllergens`: dish must not contain excluded allergens and must have at least one declared allergen (`d.allergens is not empty`). Empty/undeclared allergen sets are excluded from exclude-filter results because unknown is not safe.
  - Include and exclude cannot overlap.
  - Allergen values accepted as db-value strings (case-insensitive, CSV or repeated params).

## Budget Constraints

Source: `UserService`/profile, `CartService.validateBudget`, `CheckoutService.validateBudget`, `EvalTokenService`, `AuthService`.

- `budgetLimit` is stored on `UserProfile` (nullable). `confirmationThreshold` is stored on profile and required (non-null).
- Defaults:
  - Registration creates profile with `confirmationThreshold=2000.00`, `budgetLimit=null`.
  - Eval token creates profile with requested budget and `confirmationThreshold=2000.00`.
- Cart enforces budget on subtotal (item subtotal only): when `budgetLimit` is not null and cart subtotal exceeds it, add/update fails with HTTP 409 `Cart subtotal <x> exceeds your budget of <y>`.
- Checkout preview/confirm recalculates and enforces same budget rule against item total (`calculation.itemTotal()`), not grand total.
- Profile update can set/clear `budgetLimit` (>=0) and must set `confirmationThreshold` (>=0).

## Restaurant Availability

Source: `RestaurantOpenStatusCalculator` usage in `DishEligibilityValidator`, `RestaurantRepository.search/searchAll`, `RestaurantService`.

- Cart/checkout dish eligibility requires restaurant to be currently open (`RestaurantOpenStatusCalculator.isOpenNow(...)` using restaurant `isOpen`, open/close times, closesNextDay). Closed restaurant -> 409 `Restaurant is currently closed`.
- Dish must be `isAvailable == true` for cart/checkout; unavailable -> 409 `Dish is not available`.
- Restaurant discovery `isOpen` filter evaluates current time against restaurant open window (including overnight close-next-day). `veg=true` filter requires at least one available VEG dish.

## ETA Calculation

Source: `RestaurantService.search`, `RestaurantRepository.findMinAvailablePrepMinutesByRestaurantIds`.

- ETA filter is only applied when `maxEtaMinutes` is provided.
- `maxEtaMinutes` requires both `lat` and `lng`; lat/lng must be paired.
- ETA formula (per candidate restaurant): `ceil(minAvailablePrepMinutes + (distanceKm / 20.0) * 60.0)`.
- `minAvailablePrepMinutes` is min `prepMinutes` among available dishes for restaurant; if none found, default 30 minutes.
- Distance uses Haversine formula (earth radius 6371 km).
- With ETA filter, service pre-filters via DB query, computes ETA in memory, then paginates filtered list.

## Cart Validation

Source: `CartService`, `CartLimits`, `DishEligibilityValidator`.

- Cart is per-user active cart (`CartStatus.ACTIVE`); GET creates one if missing.
- Add/update validates: quantity 1..999, dish exists, user/profile exist, restaurant open now, dish available, diet compatibility, allergen safety, budget.
- Adding same dish merges quantities; merged quantity cannot exceed 999.
- Cart item update/remove require item in active cart (locked for update); missing -> 404.
- Clear cart empties active cart.
- Cart stores item unit price snapshot; checkout recalculation uses current dish prices for calculation and updates snapshots before finalizing checkout.

## Checkout Confirmation

Source: `CheckoutService`, `PlaceOrderRequest`, config.

- Preview requires non-empty active cart and owned active delivery address.
- Preview stores a confirmation record (hashed token) with cart version, address, totals, currency, snapshot hash, expiry.
- `confirmationRequired` is `grandTotal > profile.confirmationThreshold`.
- Confirmation TTL: `twiggy.checkout.confirmation-ttl-minutes` (default 15 minutes).
- Confirm requires `confirm=true` and matching `confirmationId`.
- Confirm rejects when: confirmation invalid/expired/used-mismatch, user mismatch, address mismatch, cart mismatch, cart version changed, cart checked out, snapshot/totals/currency changed, cart empty.
- Used confirmation for same user/checkout can return existing checkout detail (idempotent response path).

## Order Lifecycle

Source: `OrderStatusPolicy`, `CheckoutFulfillmentService`, `RestaurantOrderService`, `OrderService`.

- Order statuses: `PLACED, ACCEPTED, PREPARING, OUT_FOR_DELIVERY, DELIVERED, CANCELLED, REJECTED`.
- Checkout fulfillment creates one order per restaurant group, initial status `PLACED`, payment status `NOT_REQUIRED`, with initial status history (`null -> PLACED`, actor CUSTOMER).
- Allowed transitions (policy): `PLACED -> ACCEPTED|REJECTED|CANCELLED`, `ACCEPTED -> PREPARING|CANCELLED`, `PREPARING -> OUT_FOR_DELIVERY|CANCELLED`, `OUT_FOR_DELIVERY -> DELIVERED|CANCELLED`; terminal states have no outgoing transitions.
- Restaurant operator actions:
  - Accept: `PLACED -> ACCEPTED`.
  - Reject: `PLACED -> REJECTED` (reason default "Rejected by restaurant").
  - Status update endpoint: only targets `PREPARING|OUT_FOR_DELIVERY|DELIVERED` and enforces valid restaurant transitions.
- Delivery simulation policy exists (`nextDeliverySimulationStatus`: ACCEPTED->PREPARING->OUT_FOR_DELIVERY->DELIVERED) but simulation is controlled by config (`twiggy.delivery.simulation.enabled`, default false); no controller found.

## Cancellation and Refund Rules

Source: `RefundService`, `OrderStatusPolicy`, `RestaurantOrderService`, `OrderController`.

- Customer can cancel an order only when status is `PLACED` or `ACCEPTED`; otherwise 409 `Order can no longer be cancelled`.
- Customer order cancel endpoint sets status to `CANCELLED` (if not already), records status history with actor `CUSTOMER` and reason (default `Cancelled by customer`).
- Customer checkout cancel cancels cancellable non-cancelled orders in checkout. It fails if checkout has no orders or contains any non-cancelled order that is no longer cancellable. Already-cancelled orders are skipped.
- Restaurant rejection transitions order to `REJECTED` and invokes refund preparation/execution hooks.
- Active payment/refund gateway workflow is removed: `prepareRefundForOrder` returns null and `executePreparedRefund` is no-op; cancel/reject responses return `refund: null` and no new refund records are created.
- Refund history/detail endpoints remain read-only for existing refund records.
- Payment status on newly fulfilled orders is `NOT_REQUIRED` (from fulfillment code); no active payment capture flow was found in controllers.
