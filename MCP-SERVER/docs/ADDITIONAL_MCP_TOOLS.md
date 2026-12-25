# Additional MCP Tools (Phase 5C)

Status: Implemented in MCP server (FastMCP). Verified against Twiggy-Genie-Backend Spring controllers/DTOs on 2026-03-13 (source read-only). No live backend integration was executed; verification is code-inspection + mocked tests.

## Scope

Adds exactly these 6 customer MCP tools (all existing 8 mandatory tools unchanged):
- `get_current_user`
- `update_preferences`
- `list_addresses`
- `create_address`
- `update_address`
- `set_default_address`

Not implemented: allergy tools, operator/admin endpoints, eval-token tool.

## Common safety/auth behavior

- Auth: request-scoped Bearer JWT extracted by `AuthContextMiddleware` from `Authorization` header; forwarded per backend request via `BackendApiClient` (`Authorization: Bearer <token>`). No token accepted as tool arg, no token returned, no token stored in shared mutable global state.
- No `userId` tool argument. Backend identifies user from JWT (`CurrentUserService.requireUserId()`).
- Ownership/isolation: backend enforces user-scoped access (`/api/v1/users/me...`); MCP never targets another user.
- Mutations (`update_preferences`, `create_address`, `update_address`, `set_default_address`): no automatic retry. On timeout/connection error MCP returns failure; state may be unknown.
- Catalog/user-provided text treated as untrusted data (descriptions note this).
- Error mapping: backend 4xx/5xx mapped via existing `to_tool_error`; missing auth rejected before backend call.

## Tool contracts

### 1) `get_current_user`
- Purpose: fetch authenticated customer's profile/preferences.
- Input schema: `{}` (no fields; extra fields forbidden).
- Output schema: `{id: UUID, email: string, displayName: string|null, phone: string|null, dietType: "VEG"|"NONVEG"|"EGG"|"JAIN"|null, city: string|null, budgetLimit: decimal|null, confirmationThreshold: decimal, profile_notice: string}`.
- Backend mapping: `GET /api/v1/users/me` -> `UserController#getCurrentUser` -> `ApiResponse<CurrentUserResponse>`.
- Notes: exposes only fields present in `CurrentUserResponse` (id,email,displayName,phone,dietType,city,budgetLimit,confirmationThreshold). Does not expose password hash, roles, status, email verification, or credentials.

### 2) `update_preferences`
- Purpose: update authenticated customer's saved food preferences.
- Input schema: `{confirmUpdate: boolean (required), dietType?: "VEG"|"NONVEG"|"EGG"|"JAIN"|null (EGGETARIAN alias accepted -> EGG), city?: string|null (max 50), budgetLimit?: decimal|null (0..99999999.99), confirmationThreshold?: decimal (0..99999999.99)}`. Extra fields forbidden.
- Confirmation/intent: `confirmUpdate` must be `true`; service rejects otherwise before mutation.
- Output schema: same as `get_current_user`.
- Backend mapping: read-merge-write. `GET /api/v1/users/me` then `PUT /api/v1/users/me` body `{dietType, city, budgetLimit, confirmationThreshold}` -> `UserController#updateCurrentUser` with `UpdateUserProfileRequest`.
- Field handling (verified): backend PUT is full replacement of preference fields; omitted nullable fields clear stored value; `confirmationThreshold` is required non-null. MCP preserves omitted fields by merging current profile values into the PUT body. Explicitly provided fields are updated; explicit `confirmationThreshold=null` rejected. `city` blank string normalized to null (explicit clear) only when provided.
- Safety: no auto-retry; no unrelated preference changes (merge preserves omitted values); no userId accepted.

### 3) `list_addresses`
- Purpose: list authenticated customer's saved addresses.
- Input schema: `{}`.
- Output schema: `{addresses: AddressOutput[], totalAddresses: int, untrusted_notice: string}` where `AddressOutput={id: UUID, label: string|null, line1, line2, city, state, postalCode, lat, lng, contactPhone, isDefault: bool, untrusted_notice}`.
- Backend mapping: `GET /api/v1/users/me/addresses` -> `DeliveryAddressController#list` -> `ApiResponse<List<AddressResponse>>`.

### 4) `create_address`
- Purpose: create saved delivery address for authenticated customer.
- Input schema: `{line1: string(1..200, required), city: string(1..50, required), label?: "HOME"|"WORK"|"OTHER"|null, line2?: string|null(<=200), state?: string|null(<=50), postalCode?: string|null(6 digits), lat?: decimal|null(-90..90), lng?: decimal|null(-180..180), contactPhone?: string|null(7-19 digits, optional +), isDefault?: boolean=false}`. lat/lng must be provided together. Extra fields forbidden.
- Output schema: `{address: AddressOutput, created: true, untrusted_notice}`.
- Backend mapping: `POST /api/v1/users/me/addresses` body matches `CreateAddressRequest` (`label,line1,line2,city,state,postalCode,lat,lng,contactPhone,isDefault`).
- Notes: does not auto-default unless `isDefault` explicitly true (default false). No auto-retry.

### 5) `update_address`
- Purpose: update existing saved address owned by authenticated customer.
- Input schema: `{addressId: UUID (required), line1: string(1..200, required), city: string(1..50, required), label?: "HOME"|"WORK"|"OTHER"|null, line2?: string|null, state?: string|null, postalCode?: string|null(6 digits), lat?: decimal|null, lng?: decimal|null, contactPhone?: string|null}`. lat/lng pair validated. Extra fields forbidden.
- Output schema: `{address: AddressOutput, updated: true, untrusted_notice}`.
- Backend mapping: `PUT /api/v1/users/me/addresses/{id}` body matches `UpdateAddressRequest` (no isDefault; default changed via PATCH endpoint).
- Notes: UUID validated; ownership enforced by backend; no userId; no auto-retry.

### 6) `set_default_address`
- Purpose: set an existing saved address as default.
- Input schema: `{addressId: UUID}`.
- Output schema: `{address: AddressOutput, defaultUpdated: true, untrusted_notice}`.
- Backend mapping: `PATCH /api/v1/users/me/addresses/{id}/default` -> `DeliveryAddressController#setDefault`.
- Notes: UUID validated; ownership enforced by backend; no fabricated success (returns backend response).

## Verified backend contract sources

- `src/main/java/com/twiggy/genie/user/controller/UserController.java` (`GET/PUT /api/v1/users/me`)
- `src/main/java/com/twiggy/genie/user/dto/request/UpdateUserProfileRequest.java` (dietType nullable, city nullable, budgetLimit nullable, confirmationThreshold required NotNull; blank city -> null)
- `src/main/java/com/twiggy/genie/user/dto/response/CurrentUserResponse.java` (safe fields only)
- `src/main/java/com/twiggy/genie/user/service/UserService.java` (PUT full replacement of preference fields via `profile.updatePreferences`)
- `src/main/java/com/twiggy/genie/enums/DietType.java` (`VEG, NONVEG, EGG, JAIN`)
- `src/main/java/com/twiggy/genie/address/controller/DeliveryAddressController.java` (`POST/GET/GET{id}/PUT{id}/DELETE{id}/PATCH{id}/default`)
- `src/main/java/com/twiggy/genie/address/dto/request/CreateAddressRequest.java` (label HOME/WORK/OTHER, line1 required, line2 optional, city required, state optional, postalCode 6 digits, lat/lng bounds, contactPhone pattern, isDefault boolean)
- `src/main/java/com/twiggy/genie/address/dto/request/UpdateAddressRequest.java` (same as create without isDefault)
- `src/main/java/com/twiggy/genie/address/dto/response/AddressResponse.java`

## MCP files

- Schemas: `src/mcp_server/schemas/users.py`, `src/mcp_server/schemas/addresses.py`
- Services: `src/mcp_server/services/users.py`, `src/mcp_server/services/addresses.py`
- Tools: `src/mcp_server/tools/users.py`, `src/mcp_server/tools/addresses.py`
- Client methods: `src/mcp_server/clients/backend_client.py` (`get_current_user`, `update_current_user`, `list_addresses`, `create_address`, `update_address`, `set_default_address`, plus `patch`)
- Registration: `src/mcp_server/server/app.py`

## Tests

Added:
- `tests/unit/test_user_schemas.py`
- `tests/unit/test_user_service.py`
- `tests/unit/test_address_schemas.py`
- `tests/unit/test_address_service.py`
- `tests/integration/test_user_address_tools.py` (MCP protocol registration/calls, auth propagation, missing auth, 401/403/404/5xx, timeout/no-retry, invalid input, cross-user token isolation)

## Known limitations / notes

- `update_preferences` uses read-merge-write to preserve omitted fields because backend PUT clears omitted nullable fields; this is two backend calls (GET then PUT). PUT is not retried.
- Clearing nullable fields (dietType/city/budgetLimit) is possible only when explicitly provided as null/blank where schema allows; MCP flat tool args currently omit None-valued optional args so normal omission preserves existing values.
- No live backend verification performed (mocked tests only).
