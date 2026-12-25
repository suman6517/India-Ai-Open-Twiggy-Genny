# Backend Gap Analysis (for MCP/AI Agent)

Source-verified. No invented endpoints.

## Summary

| Area | Status | Notes |
|---|---|---|
| Auth (register/login/refresh/logout) | IMPLEMENTED | JWT + refresh token flow |
| Eval token bootstrap | IMPLEMENTED | `/api/eval/token`, gated by `twiggy.eval.enabled` (default false) |
| User profile read/update | IMPLEMENTED | diet/city/budget/confirmationThreshold only |
| Address CRUD + default + checkout selection | IMPLEMENTED | active user-scoped addresses |
| Allergy read/update API | IMPLEMENTED | GET/PUT `/api/v1/users/me/allergies` (user-scoped, validated, atomic replacement) |
| Restaurant search/menu | IMPLEMENTED | includes veg + ETA + actual opening-hours eval |
| Cart CRUD/validation | IMPLEMENTED | diet/allergen/budget/open/availability |
| Checkout preview/confirm | IMPLEMENTED | confirmationId hashed/expiry/single-use/snapshot/atomic |
| Order tracking/cancel | IMPLEMENTED | real status/history; no gateway refund creation |
| Restaurant operator ops | IMPLEMENTED (needs mapping) | operator mapping table exists but no provisioning endpoint |
| Prompt injection defense | PARTIALLY IMPLEMENTED | TextSanitizer control-char only; MCP boundary required |

## Detailed gaps

### GAP-1: Allergy management API missing (RESOLVED)
- **Implemented:** `GET /api/v1/users/me/allergies` and `PUT /api/v1/users/me/allergies` (`UserController/UserService`).
- **Behavior:** JWT-current-user scoped, full replacement, empty list clears, duplicates/nulls rejected, invalid enum rejected, atomic update.
- **Remaining:** normal registration still does not collect allergies; agent can now read/update after login.

### GAP-2: Profile update cannot express EGGETARIAN string / limited diet ergonomics (LOW)
- **Actual:** `DietType` enum is `VEG,NONVEG,EGG,JAIN`; profile PUT expects enum names. Eval accepts `eggetarian`.
- **Impact:** MCP must map `eggetarian` -> `EGG` for profile updates.

### GAP-3: Eval user has no address (MEDIUM, flow gap)
- **Actual:** eval token creates user/profile/allergens only. Checkout requires `addressId`.
- **Impact:** MCP must create address after eval login (using real user-provided details).

### GAP-4: `place_order` requires addressId + confirm + confirmationId (CONTRACT AWARENESS)
- **Actual:** `PlaceOrderRequest {addressId, confirmationId, confirm}`.
- **Impact:** not a missing feature; MCP must follow exact contract.

### GAP-5: No explicit "select address for delivery" state endpoint (LOW)
- **Actual:** selection happens by passing addressId to preview/confirm. No server-side "current selected address".
- **Impact:** MCP should manage selection in conversation.

### GAP-6: Opening-hours timezone assumption (FIXED in this pass)
- **Was:** UTC clock.
- **Now:** Asia/Kolkata clock (`SchedulingConfig`). Manual close still honored. Overnight supported.

### GAP-7: Prompt injection only partially mitigated (MEDIUM)
- **Actual:** `TextSanitizer` strips control chars in restaurant descriptions; no semantic injection detection.
- **Impact:** MCP/agent must treat catalog fields as untrusted data.

### GAP-8: Operator provisioning missing (LOW for customer MCP)
- **Actual:** `restaurant_operators` table exists; no runtime/admin seeding endpoint.
- **Impact:** restaurant-ops testing/manual use only.

### GAP-9: No order status webhook/push; polling only (LOW)
- **Actual:** tracking endpoint returns current status/history.
- **Impact:** agent polls.

## Recommended additional MCP tools
1. `get_current_user` (GET /api/v1/users/me)
2. `update_preferences` (PUT /api/v1/users/me)
3. `list_addresses` (GET /api/v1/users/me/addresses)
4. `create_address` (POST /api/v1/users/me/addresses)
5. `update_address` (PUT /api/v1/users/me/addresses/{id})
6. `set_default_address` (PATCH /api/v1/users/me/addresses/{id}/default)
7. `list_orders` (GET /api/v1/orders)
8. `get_order_detail` (GET /api/v1/orders/{id})

## Backend changes required before AI agent development
- **Allergy API:** implemented (GET/PUT `/api/v1/users/me/allergies`).
- **Remaining optional:** accept `eggetarian` alias in profile update (or enforce MCP mapping) for consistency with eval contract.
- **Optional but useful:** accept `eggetarian` alias in profile update DTO (or document mapping in MCP).
- **No change needed:** checkout preview/confirm, cart, order tracking/cancel, address CRUD, search/menu, eval token.

## Suggested next implementation phase
1. Implement allergy read/update backend API (small, additive, no migration if using existing `user_allergens`).
2. Build MCP server tools (core 8 + address/preference/user helpers) with strict schema mapping.
3. Add agent orchestration with confirmation guardrails (preview -> explicit confirm -> place_order), address collection step, and untrusted-data prompt boundary.
4. Add E2E tests for eval-token -> address -> search/menu -> cart -> preview -> confirm -> track/cancel.
