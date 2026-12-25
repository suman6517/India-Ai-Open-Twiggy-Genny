# Allergy Management API (Grounded)

## Current implementation status: IMPLEMENTED (read + update + enforcement)

### What exists

1. **Data model (implemented)**
- `entity.AppUser` has `@ElementCollection` `Set<Allergen> allergens` stored in `user_allergens` (`user_id`, `allergen`) with `AllergenConverter`.
- `enums.Allergen`: `DAIRY, GLUTEN, SOY, PEANUT, TREE_NUT, EGG, SHELLFISH` (DB values `dairy, gluten, soy, peanut, tree_nut, egg, shellfish`).
- Dish allergens: `entity.Dish` has allergen set (`dish_allergens`); repository loads allergens for detail/cart checks (`DishRepository.findDetailById`, `findAllByIdIn`).

2. **Allergy capture at eval-token creation (implemented)**
- `POST /api/eval/token` (`EvalTokenController`/`EvalTokenService`) accepts `allergens` array and persists to `AppUser.allergens`.
- Invalid allergen -> 400 (`InvalidRegistrationException`).

3. **Enforcement in cart/checkout (implemented)**
- `cart.service.DishEligibilityValidator#validate`:
  - if user has no saved allergens: no allergen block.
  - if user has allergens and dish allergens are empty: **reject** with `"Dish allergen information is unavailable and cannot be considered safe"` (treats undeclared/unknown as unsafe).
  - if dish has declared allergens: reject on any declared conflict with `"Dish contains your saved allergen(s): ..."`.
- Cart: enforced on add (`CartService#addItem`) and update (`CartService#updateItem`) and uses `DishRepository.findDetailById`.
- Checkout: enforced during recalculation (`CheckoutService#calculate` calls `DishEligibilityValidator.validate` for every cart line) before preview confirmation creation and before place-order fulfillment.

4. **Discovery/search behavior (implemented, conservative)**
- `DishSearchRequest`/`DishService`/`DishRepository`: allergen include/exclude filters are declaration-based.
- Exclude filter only matches dishes with at least one declaration and no excluded allergen; empty/undeclared allergen set is **not** treated as safe.

### Endpoints (implemented)

| Method | Path | Auth | Controller#method | Request | Response |
|---|---|---|---|---|---|
| GET | `/api/v1/users/me/allergies` | JWT (current user only) | `UserController#getCurrentUserAllergies` | - | `ApiResponse<UserAllergiesResponse>` `{"success":true,"message":"User allergies retrieved successfully","data":{"allergens":["DAIRY","PEANUT"]}}` |
| PUT | `/api/v1/users/me/allergies` | JWT (current user only) | `UserController#updateCurrentUserAllergies` | `UpdateUserAllergiesRequest` `{"allergens":["PEANUT","DAIRY"]}` | `ApiResponse<UserAllergiesResponse>` `{"success":true,"message":"User allergies updated successfully","data":{"allergens":["DAIRY","PEANUT"]}}` |

### Request/response schema
- `UpdateUserAllergiesRequest`: `{ "allergens": [Allergen, ...] }` (required field). Full replacement.
- `UserAllergiesResponse`: `{ "allergens": [Allergen, ...] }` sorted by enum name.
- Supported enum values (`com.twiggy.genie.enums.Allergen`): `DAIRY, GLUTEN, SOY, PEANUT, TREE_NUT, EGG, SHELLFISH`.

### Validation / behavior
- User identified from JWT only (`CurrentUserService.requireUserId()`); no userId accepted in request.
- Invalid enum value -> 400 (JSON parse/validation error via global handler).
- `null` allergen element or missing `allergens` -> 400 (`InvalidAllergyRequestException`).
- Duplicate allergen values -> 400 (`InvalidAllergyRequestException`, `"Duplicate allergen: ..."`)
- Empty list `[]` clears all saved allergies (replaces with empty set).
- Update is atomic/transactional (`UserService.updateCurrentUserAllergies`, `@Transactional`); replaces collection via `AppUser.replaceAllergens()`.
- Cross-user isolation: reads/writes only current authenticated user.

### How `allergensDeclared=false` is handled
- `DishResponse` includes `allergens` and `allergensDeclared` (false when no allergen rows exist).
- `DishMapper`/DTO docs: false means unknown/undeclared, **not** safe. True is not a completeness guarantee.
- Safety enforcement: when a customer has saved allergens, undeclared dish allergens are rejected by `DishEligibilityValidator`.

### Can user update allergy info?
- **No existing API** for updating user allergies after creation.
- Eval-token flow can only set allergies when creating a fresh eval user.

### Does backend reject unsafe orders?
- **Yes, for known/declared conflicts and undeclared allergen data when user has allergies** (cart add/update and checkout preview/place recalculation).
- Rejection is a business conflict (`CartBusinessException` / checkout conflict path as surfaced by global handler).

### Recommended MCP/agent handling
- Agent must not assume undeclared allergens are safe.
- Agent should collect allergies at onboarding and explain that current backend cannot update allergies through profile endpoint (only eval-token bootstrap sets them).
- For existing users without allergy endpoint, agent can only read profile prefs (no allergies) and must be cautious.


### Effect on cart/checkout
- Allergies are stored on `AppUser.user_allergens` and enforced by `DishEligibilityValidator` (used by cart add/update and checkout preview/place recalculation).
- Existing cart items are **not** auto-removed when allergies change (no silent mutation), but subsequent cart revalidation and checkout preview/place will reject unsafe items based on saved allergies.
- `allergensDeclared=false` remains unsafe for users with saved allergies (unchanged).

### Remaining notes
- Normal registration does not collect allergies; eval token can set allergies at creation; authenticated users can now manage allergies via these endpoints.
