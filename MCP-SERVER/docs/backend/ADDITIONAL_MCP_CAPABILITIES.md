# Additional MCP Capabilities (Beyond 8 Core Tools)

## Status legend
- IMPLEMENTED: endpoint exists and works in code
- PARTIALLY IMPLEMENTED: exists but incomplete for agent need
- MISSING: no endpoint

## A. Address management

| Capability | Status | Endpoint | Notes |
|---|---|---|---|
| List saved addresses | IMPLEMENTED | `GET /api/v1/users/me/addresses` | user-scoped; returns active addresses sorted default-first |
| Add new address | IMPLEMENTED | `POST /api/v1/users/me/addresses` | validates label/coords/phone/postalCode |
| Update address | IMPLEMENTED | `PUT /api/v1/users/me/addresses/{id}` | full field update; no isDefault flag |
| Delete/deactivate address | IMPLEMENTED | `DELETE /api/v1/users/me/addresses/{id}` | soft deactivate (204) |
| Set default address | IMPLEMENTED | `PATCH /api/v1/users/me/addresses/{id}/default` | sets selected active address default |
| Select address for delivery | IMPLEMENTED (via checkout) | `POST /api/v1/checkout/preview` / `POST /api/v1/checkout/confirm` with `addressId` | checkout validates active owned address |

## B. User preferences

| Capability | Status | Endpoint | Notes |
|---|---|---|---|
| Retrieve dietary preferences | IMPLEMENTED | `GET /api/v1/users/me` | returns dietType/city/budgetLimit/confirmationThreshold |
| Update dietary preferences | IMPLEMENTED | `PUT /api/v1/users/me` | full replacement of preference fields; confirmationThreshold required |
| VEG/NONVEG/JAIN/EGGETARIAN support | PARTIALLY IMPLEMENTED | enum + eval mapping | Profile enum: `VEG,NONVEG,EGG,JAIN`. Eval token accepts `eggetarian` and maps to `EGG`. Profile PUT expects enum names (EGG). |
| Change preferences during conversation | PARTIALLY IMPLEMENTED | `PUT /api/v1/users/me` | possible via API, but no allergy field and no cart revalidation side effect |
| Preference changes affect existing cart | PARTIALLY IMPLEMENTED | cart/checkout revalidation | existing cart not auto-updated; add/update/preview/place revalidate and may reject |

## C. Allergy management

| Capability | Status | Endpoint | Notes |
|---|---|---|---|
| Retrieve saved allergies | MISSING | - | no API field/endpoint |
| Add/remove allergies | MISSING | - | no API; only eval-token creation sets allergens |
| allergensDeclared=false handling | IMPLEMENTED | dish/cart/checkout logic | undeclared treated as unsafe when user has allergies |
| Update allergy info | MISSING | - | no endpoint |
| Backend rejects unsafe orders | IMPLEMENTED | cart/checkout validation | declared conflicts rejected; undeclared rejected when user has allergens |

## D. Checkout & ordering

| Capability | Status | Endpoint | Notes |
|---|---|---|---|
| Cart validation | IMPLEMENTED | cart endpoints + checkout | diet/allergen/restaurant-open/dish-availability/budget/quantity |
| Checkout preview | IMPLEMENTED | `POST /api/v1/checkout/preview` | requires addressId; returns confirmationId + expiry + totals snapshot |
| Address validation | IMPLEMENTED | checkout service | must be active address owned by user |
| Confirmation ID lifecycle | IMPLEMENTED | preview/confirm + `checkout_confirmations` | hashed token, bound to user/cartVersion/address/snapshot, expires, single-use, atomic consume |
| Order placement | IMPLEMENTED | `POST /api/v1/checkout/confirm` | requires addressId+confirmationId+confirm=true; creates PLACED/NOT_REQUIRED per-restaurant |
| Tracking | IMPLEMENTED | `GET /api/v1/orders/{orderId}/tracking` | real status + history |
| Cancellation | IMPLEMENTED | `POST /api/v1/orders/{orderId}/cancel` (and checkout cancel) | ownership + cancellable-state checks; no gateway refund creation |
| Order lifecycle simulation | IMPLEMENTED (service/scheduler support) | `order` lifecycle + delivery scheduler config | status policy supports PLACED->ACCEPTED->PREPARING->OUT_FOR_DELIVERY->DELIVERED (+ cancel/reject rules); simulation gated by `twiggy.delivery.simulation.enabled` |

## E. Search/menu capabilities relevant to MCP

| Capability | Status | Endpoint | Notes |
|---|---|---|---|
| Restaurant search filters (cuisine/veg/price/rating/ETA/open) | IMPLEMENTED (with contract specifics) | `GET /api/v1/restaurants` | supports cuisine,name,city,minRating,priceBand,isOpen,veg,maxEtaMinutes(+lat/lng),sort/page |
| ETA definition | IMPLEMENTED | search service | min available prep minutes (fallback 30) + haversine distance/20kmh; requires lat/lng when maxEtaMinutes used |
| Opening hours actual evaluation | IMPLEMENTED | calculator + search/mapper/eligibility | Asia/Kolkata clock, overnight windows supported, manual isOpen=false hard-close |
| Menu/dish details | IMPLEMENTED | `/api/v1/restaurants/{id}/dishes`, `/api/v1/dishes/{id}` | rich dish filters available |
| Prompt injection protection (backend) | PARTIALLY IMPLEMENTED | `TextSanitizer` + mapper | control-char sanitization only; MCP must enforce data-not-instructions boundary |

## Additional MCP tools recommended (beyond core 8)
- `get_current_user` -> `GET /api/v1/users/me`
- `update_preferences` -> `PUT /api/v1/users/me` (limited; no allergens)
- `list_addresses` -> `GET /api/v1/users/me/addresses`
- `create_address` -> `POST /api/v1/users/me/addresses`
- `set_default_address` -> `PATCH /api/v1/users/me/addresses/{id}/default`
- `list_orders` / `get_order_detail` -> `GET /api/v1/orders`, `GET /api/v1/orders/{orderId}`
- (If needed) `get_restaurant_details` -> `GET /api/v1/restaurants/{id}`

Do not add allergy tools until backend endpoints exist.
