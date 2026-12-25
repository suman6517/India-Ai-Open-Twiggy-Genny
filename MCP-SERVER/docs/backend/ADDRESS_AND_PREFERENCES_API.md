# Address & Preferences API (Grounded)

## Address management (IMPLEMENTED)

Controller: `address.controller.DeliveryAddressController` (`/api/v1/users/me/addresses`, JWT required via SecurityConfig; user resolved by `CurrentUserService.requireUserId()`).
Service: `address.service.DeliveryAddressService` (transactional for mutations; user-scoped; locks user address mutations).

| Capability | Status | Method/Path | Controller#method | Request DTO | Response |
|---|---|---|---|---|---|
| List saved addresses | IMPLEMENTED | `GET /api/v1/users/me/addresses` | `DeliveryAddressController#list` | - | `200 ApiResponse<List<AddressResponse>>` |
| Get one address | IMPLEMENTED | `GET /api/v1/users/me/addresses/{id}` | `#get` | path UUID | `200 ApiResponse<AddressResponse>` |
| Add address | IMPLEMENTED | `POST /api/v1/users/me/addresses` | `#create` | `CreateAddressRequest` | `201 ApiResponse<AddressResponse>` |
| Update address | IMPLEMENTED | `PUT /api/v1/users/me/addresses/{id}` | `#update` | `UpdateAddressRequest` | `200 ApiResponse<AddressResponse>` |
| Deactivate/delete address | IMPLEMENTED (soft deactivate) | `DELETE /api/v1/users/me/addresses/{id}` | `#deactivate` | path UUID | `204 No Content` |
| Set default address | IMPLEMENTED | `PATCH /api/v1/users/me/addresses/{id}/default` | `#setDefault` | path UUID | `200 ApiResponse<AddressResponse>` |
| Select address for delivery | IMPLEMENTED (by passing `addressId`) | used by checkout: `POST /api/v1/checkout/preview` `{addressId}` and `POST /api/v1/checkout/confirm` `{addressId,confirmationId,confirm}` | `CheckoutController`/`CheckoutService` | see checkout | checkout preview/detail |

### Request/response schema

`address.dto.request.CreateAddressRequest`:
```json
{
  "label": "HOME|WORK|OTHER",
  "line1": "required, <=200",
  "line2": "optional, <=200",
  "city": "required, <=50",
  "state": "optional, <=50",
  "postalCode": "optional, 6 digits",
  "lat": -90.0,
  "lng": 180.0,
  "contactPhone": "+919999999999",
  "isDefault": true
}
```
Validation: label normalized uppercase, must match HOME/WORK/OTHER; postalCode `^[0-9]{6}$`; contactPhone `^\\+?[0-9]{7,19}$`; lat/lng decimal bounds.

`UpdateAddressRequest`: same fields as create except no `isDefault` (default is changed via PATCH /default).

`AddressResponse`:
```json
{"id":"uuid","label":"HOME","line1":"...","line2":null,"city":"...","state":"...","postalCode":"560001","lat":12.971,"lng":77.594,"contactPhone":"...","isDefault":true}
```

### Business rules / errors
- User-scoped; not found/foreign address -> `AddressNotFoundException` (mapped by GlobalExceptionHandler).
- Lat/lng pair validation in service (`validateCoordinatePair`).
- First address or `isDefault=true` makes default; default switch flushes to satisfy partial unique index.
- Deactivate is soft-delete (`isActive=false`); cannot use inactive address for checkout (`CheckoutService.requireAddress` checks active by user).
- Checkout requires an active owned address (`AddressNotFoundException` if missing/not owned/inactive).

## User preferences (IMPLEMENTED, limited scope)

Controller: `user.controller.UserController` (`/api/v1/users/me`).
Service: `user.service.UserService`.

| Capability | Status | Method/Path | Controller#method | Request DTO | Response DTO |
|---|---|---|---|---|---|
| Retrieve current dietary/preferences | IMPLEMENTED | `GET /api/v1/users/me` | `UserController#getCurrentUser` | - | `ApiResponse<CurrentUserResponse>` |
| Update dietary preferences/profile prefs | IMPLEMENTED | `PUT /api/v1/users/me` | `#updateCurrentUser` | `UpdateUserProfileRequest` | `ApiResponse<CurrentUserResponse>` |

### Schemas

`CurrentUserResponse`:
```json
{"id":"uuid","email":"...","displayName":"...","phone":null,"dietType":"VEG","city":"Bengaluru","budgetLimit":500.00,"confirmationThreshold":2000.00}
```

`UpdateUserProfileRequest` (full replacement of preference fields):
```json
{"dietType":"VEG","city":"Bengaluru","budgetLimit":500.00,"confirmationThreshold":2000.00}
```
- `dietType`: nullable (`DietType` enum). Omitted/null clears stored value.
- `city`: nullable, <=50.
- `budgetLimit`: nullable, 0..99999999.99.
- `confirmationThreshold`: **required** (NotNull), 0..99999999.99.
- Unknown JSON properties ignored (`@JsonIgnoreProperties(ignoreUnknown=true)`).

### Diet support
- `enums.DietType`: `VEG, NONVEG, EGG, JAIN`.
- "EGGETARIAN" is accepted by **eval token** endpoint as input string mapped to `EGG` (`EvalTokenService.parseDiet`), but **profile update API** accepts `DietType` enum names (`EGG`, not `EGGETARIAN`).
- No separate "VEGAN" enum.

### Effect of preference changes
- No endpoint revalidates or mutates existing cart items when profile changes.
- New cart add/update and checkout preview/place enforce diet/allergens/budget at time of action (`DishEligibilityValidator`, `CartService`, `CheckoutService`).
- Therefore existing cart can become invalid later; checkout/validation will reject with conflict/business error when revalidated.

### Gaps
- No allergy update endpoint (see `ALLERGY_MANAGEMENT_API.md`).
- No partial PATCH for profile; PUT requires confirmationThreshold.
