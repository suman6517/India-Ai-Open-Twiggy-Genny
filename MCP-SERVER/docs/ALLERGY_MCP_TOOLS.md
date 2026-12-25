# Allergy MCP Tools (Phase 5D)

## Scope

Implemented exactly two customer MCP tools:
- `get_allergy_profile`
- `update_allergy_profile`

No existing 14 MCP tools were modified. Spring Boot backend was not modified.

## Backend Contract Verification (read-only)

Verified against:
- `Twiggy-Genie-Backend/.../user/controller/UserController.java`
- `Twiggy-Genie-Backend/.../user/service/UserService.java`
- `Twiggy-Genie-Backend/.../user/dto/request/UpdateUserAllergiesRequest.java`
- `Twiggy-Genie-Backend/.../user/dto/response/UserAllergiesResponse.java`
- `Twiggy-Genie-Backend/.../enums/Allergen.java`
- `Twiggy-Genie-Backend/.../exception/InvalidAllergyRequestException.java`
- `docs/backend/ALLERGY_MANAGEMENT_API.md`

Verified endpoints:
- `GET /api/v1/users/me/allergies` (Bearer JWT, user from JWT)
  - Response: `{"success":true,"message":"User allergies retrieved successfully","data":{"allergens":["DAIRY","PEANUT"]}}`
- `PUT /api/v1/users/me/allergies` (Bearer JWT, user from JWT)
  - Request: `{"allergens":["PEANUT","DAIRY","SHELLFISH"]}`
  - Response: `{"success":true,"message":"User allergies updated successfully","data":{"allergens":["DAIRY","PEANUT","SHELLFISH"]}}`

Verified behavior:
- Supported allergens: `DAIRY, GLUTEN, SOY, PEANUT, TREE_NUT, EGG, SHELLFISH`.
- Empty list clears allergies (full replacement).
- Duplicate values rejected (400, `InvalidAllergyRequestException`).
- Null allergen element / invalid request rejected (400).
- Invalid enum rejected by request parsing/validation (400).
- Update is transactional; identity comes from JWT only.

## MCP Tool Contracts

### `get_allergy_profile`

Input schema:
```json
{}
```
- No arguments.
- Uses request-scoped Bearer token from MCP auth context.
- Calls `GET /api/v1/users/me/allergies`.
- Returns backend-confirmed allergen list; empty list when none saved.

Output (structured):
```json
{
  "allergens": ["DAIRY", "PEANUT"],
  "supportedAllergens": ["DAIRY","GLUTEN","SOY","PEANUT","TREE_NUT","EGG","SHELLFISH"],
  "profile_notice": "...",
  "safety_notice": "..."
}
```

### `update_allergy_profile`

Input schema:
```json
{
  "allergens": ["PEANUT", "DAIRY"],
  "confirmUpdate": true
}
```
- Strict schema (`extra="forbid"`).
- `allergens` is required full-replacement list of supported allergen strings.
- `confirmUpdate` is required boolean.
- Local validation: supported enum values only, no null elements, no duplicates, no unknown fields.
- Local confirmation gate: if `confirmUpdate` is not `true`, tool raises error and does **not** call backend.
- Empty list is allowed only with explicit confirmation and clears saved allergies.
- Calls `PUT /api/v1/users/me/allergies` with `{"allergens": [...]}`.
- Returns backend-confirmed allergen list.

## Security / Safety Safeguards

- Request-scoped JWT is read from MCP auth context; never accepted as tool arg; never returned/logged.
- No `userId` tool argument; backend enforces ownership from JWT.
- No global mutable auth state.
- Mutation has no automatic retry (backend client makes one request; tests assert single call on timeout/connection failure).
- Allergies are separate from dietary preferences; tool does not change `dietType`.
- Tool does not modify cart items; existing cart/checkout safety remains backend-enforced.
- `allergensDeclared=false` remains unknown/unsafe (documented in tool descriptions/output notice; no weakening of eligibility behavior).
- Catalog/user-provided text remains untrusted; no prompt-injection handling changes.

## Files

Created:
- `src/mcp_server/schemas/allergies.py`
- `src/mcp_server/services/allergies.py`
- `src/mcp_server/tools/allergies.py`
- `tests/unit/test_allergy_schemas.py`
- `tests/unit/test_allergy_service.py`
- `tests/integration/test_allergy_tools.py`
- `docs/ALLERGY_MCP_TOOLS.md`

Modified:
- `src/mcp_server/clients/backend_client.py` (added verified allergy endpoints)
- `src/mcp_server/server/app.py` (registered allergy tools; instructions mention allergies)
- `docs/MCP_TOOL_CONTRACT_MATRIX.md`
- `docs/ARCHITECTURE.md`
- `docs/IMPLEMENTATION_PLAN.md`

## Tests

Added coverage for:
- populated/empty allergy retrieval
- successful update and confirmed empty-list clear
- invalid enum, duplicate, null element, null list, unknown field, missing confirmation, `confirmUpdate=false`
- correct method/URL/body/JWT propagation
- missing auth and 401/403/400/404/5xx mapping
- timeout/connection errors
- no automatic retry for mutation
- cross-user isolation
- MCP registration/invocation
