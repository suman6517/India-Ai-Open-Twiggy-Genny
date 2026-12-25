# MCP Requirements Reconciliation (Phase 3B)

Status: **Read-only audit / reconciliation.** No Spring Boot code modified. No MCP tools implemented.

## Scope / sources inspected

- MCP repo docs: `AGENTS.md`, `.opencode/skills/{mcp-development,springboot-api-integration,security}/SKILL.md`, `docs/backend/{API_CONTRACTS,AUTHENTICATION,BUSINESS_RULES,ERROR_HANDLING,BACKEND_CAPABILITIES}.md`, `docs/{MCP_TOOL_CONTRACT_MATRIX,MCP_AUTHENTICATION_FLOW,MCP_INTEGRATION_RISKS}.md`.
- Backend source (read-only): controllers/DTOs/services/security/config/entities/repositories/policies under `../Twiggy-Genie-Backend/src/main/java/com/twiggy/genie/` (notably auth, cart, checkout, order, restaurant, dish, delivery, security, user/profile, refund) and `../Twiggy-Genie-Backend/src/main/resources/application.yml`.
- Official requirements: user-provided message (treated as authoritative for this audit). **No official competition schema text is present in repo**; where schema details are not provided, items are marked `NEEDS VERIFICATION`.

## Requirement status summary

| # | Official requirement | Status | Evidence (backend / MCP repo) | Gap / note |
|---|---|---|---|---|
| R1 | MCP tool `search_restaurants` | Backend: IMPLEMENTED (candidate mapping) / MCP: MISSING | `RestaurantController#list` `GET /api/v1/restaurants` (`restaurant/controller/RestaurantController.java`); request `RestaurantSearchRequest`; service `RestaurantService.search`; docs `API_CONTRACTS.md`. | MCP tool not implemented (MCP repo has no tool code). Tool contract/shape must follow official spec (NEEDS VERIFICATION). |
| R2 | MCP tool `get_menu` | Backend: IMPLEMENTED (candidate mapping) / MCP: MISSING | `DishController#listByRestaurant` `GET /api/v1/restaurants/{restaurantId}/dishes` (also `GET /api/v1/dishes`, `GET /api/v1/dishes/{dishId}`) (`dish/controller/DishController.java`, `DishService`, `DishSearchRequest`, `DishResponse`). | Official "menu" scope (restaurant-only? pagination/filters?) NEEDS VERIFICATION. |
| R3 | MCP tool `add_to_cart` | Backend: IMPLEMENTED / MCP: MISSING | `CartController#addItem` `POST /api/v1/cart/items` (`cart/controller/CartController.java`), `AddCartItemRequest {dishId,quantity}`, `CartService.addItem` enforces eligibility/budget/qty. | MCP mutation-safety/idempotency handling required. |
| R4 | MCP tool `view_cart` | Backend: IMPLEMENTED / MCP: MISSING | `CartController#getCart` `GET /api/v1/cart` returns `CartResponse` (grouped by restaurant). | None on backend mapping. |
| R5 | MCP tool `preview_order` | Backend: IMPLEMENTED (as checkout preview) / MCP: MISSING | `CheckoutController#preview` `POST /api/v1/checkout/preview` (`checkout/controller/CheckoutController.java`), `CheckoutRequest{addressId}`, `CheckoutService.preview` computes pricing, stores confirmation (`CheckoutConfirmation`), returns `CheckoutPreviewResponse` incl `confirmationId`, `confirmationRequired`, `confirmationExpiresAt`, totals. | Name maps to checkout preview; "order preview" input schema NEEDS VERIFICATION (backend requires `addressId`). Preview has DB side effect (creates confirmation record). |
| R6 | MCP tool `place_order` | Backend: IMPLEMENTED (as checkout confirm) / MCP: MISSING | `CheckoutController#confirm` `POST /api/v1/checkout/confirm`, `PlaceOrderRequest{addressId,confirmationId,confirm}` (`@AssertTrue confirm`), `CheckoutService.placeOrder` validates confirmation ownership/expiry/unused/address/cart/version/snapshot/totals; locks cart; creates checkout/orders; marks cart CHECKED_OUT. | Must require genuine user confirmation; MCP must not fabricate `confirm`/confirmation. |
| R7 | MCP tool `track_order` | Backend: IMPLEMENTED / MCP: MISSING | `OrderController#getTracking` `GET /api/v1/orders/{orderId}/tracking` returns `OrderTrackingResponse` (status + statusHistory). Also detail/history endpoints exist. | Official tracking identifier/scope NEEDS VERIFICATION (orderId vs checkoutId). |
| R8 | MCP tool `cancel_order` | Backend: IMPLEMENTED (order + checkout cancel) / MCP: MISSING | `OrderController#cancelOrder` `POST /api/v1/orders/{orderId}/cancel` (`CancelOrderRequest{reason}`), `OrderService.cancelOrder`/`RefundService.cancelCustomerOrder`; also `POST /api/v1/checkouts/{checkoutId}/cancel`. Only PLACED/ACCEPTED cancellable (`OrderStatusPolicy.canCustomerCancel`). | Official cancel scope NEEDS VERIFICATION (order only or checkout too). |
| R9 | `POST /api/eval/token` creates fresh user with diet, allergens, city and budget, returns usable bearer token | PARTIALLY IMPLEMENTED / NEEDS VERIFICATION (schema) | `EvalTokenController` (`auth/controller/EvalTokenController.java`) `POST /api/eval/token`, feature-gated `@ConditionalOnProperty(name="twiggy.eval.enabled", havingValue="true")`; `SecurityConfig` permitAll only when enabled. `EvalTokenService.issue` creates new ACTIVE CUSTOMER user (`eval-<uuid>@eval.twiggy.local`) with random password hash, adds `ROLE_CUSTOMER`, stores allergens, creates `UserProfile` with diet/city/budget/confirmationThreshold=2000.00, issues access JWT. Response: `EvalTokenResponse{token}` (raw JSON). Request: `EvalTokenRequest{diet, allergens[], city, budget}`. | "Exact competition schema" not in repo: NEEDS VERIFICATION. Observed schema matches requested fields but naming/values may differ (e.g. diet accepts `veg|jain|eggetarian|nonveg`; allergens use enum names like `PEANUT`; response is `{token}` only). Token is access JWT (usable as Bearer). |
| R10 | MCP endpoint must be `/mcp` using Streamable HTTP | MISSING (MCP layer) | MCP repo has no server implementation (`src/mcp_server` contains only `__init__.py` placeholders; `main.py` prints stub). No `/mcp` transport code. | Must be implemented in MCP server with FastMCP 4.2.11 Streamable HTTP; exact mount/path config NEEDS VERIFICATION against FastMCP 4.2.11. |
| R11 | Authentication must be per user | PARTIALLY IMPLEMENTED (backend) / MISSING (MCP layer) | Backend derives identity from JWT `sub` UUID via `JwtAuthenticationFilter` + `CurrentUserService.requireUserId()`; services scope data by userId. Stateless JWT Bearer. | MCP runtime must propagate per-user token per request; no shared mutable token. No MCP auth-context implementation exists. |
| R12 | Orders require a valid confirmation ID | IMPLEMENTED (backend) | `PlaceOrderRequest` requires `confirmationId` (UUID, not null) and `confirm=true`. `CheckoutService.placeOrder` validates confirmation exists/owned/not expired/not used/matches address+cart+version+snapshot/totals/currency. | MCP must collect explicit confirmation and pass valid `confirmationId` from preview. |
| R13 | Dietary, allergen and budget guardrails must be enforced in code | IMPLEMENTED (backend) / MISSING (MCP-layer guardrails) | `DishEligibilityValidator` enforces diet compatibility, allergen conflicts, undeclared-allergen block when user has allergens; `CartService.validateBudget`/`CheckoutService.validateBudget` enforce profile budget; checkout revalidates eligibility and budget. Diet stored in profile; allergens stored on `AppUser.user_allergens`; budget in `UserProfile.budgetLimit`. | MCP must also preserve constraints, not bypass via prompt injection, and not claim undeclared allergens are safe. MCP-layer guardrail code is missing. |
| R14 | Restaurant-description prompt injections must be ignored | MISSING (MCP layer) | Backend stores/returns catalog data (`DishResponse`, restaurant descriptions) as normal fields. No MCP sanitization/instruction-boundary code exists. | Must be enforced in MCP tool outputs/prompts/agent instructions; catalog text treated as untrusted data. |
| R15 | Order lifecycle must support a simulator | IMPLEMENTED (backend, config-gated) | `delivery/DeliverySimulationJob.java` scheduled job (`@Scheduled`) advances orders one step per eligible tick when `twiggy.delivery.simulation.enabled=true`; uses `OrderStatusPolicy.nextDeliverySimulationStatus` (ACCEPTED->PREPARING->OUT_FOR_DELIVERY->DELIVERED); repository query `findIdsForDeliverySimulation`; config in `application.yml` (`DELIVERY_SIMULATION_*`). `OrderLifecycleService` records SYSTEM transitions. | No manual/HTTP trigger endpoint; simulator only advances after order is ACCEPTED (acceptance is restaurant-operator action via `/api/v1/restaurants/{id}/orders/{id}/accept`). Full end-to-end simulation may require operator action or a dev/operator simulator control (gap to confirm against competition harness). |
| R16 | Evaluations must run at least 25 sample intents | NEEDS VERIFICATION / MISSING (no evidence) | No evaluation harness/intent suite found in MCP repo or backend docs inspected for this purpose. | Competition/evaluator concern; MCP repo should include or document test/eval plan if required. |

## Official tool-name mapping (exact names)

| Official MCP tool | Backend endpoint(s) (verified) | Request/response notes | Status |
|---|---|---|---|
| `search_restaurants` | `GET /api/v1/restaurants` | Query filters incl. name/city/cuisine/rating/priceBand/isOpen/veg/ETA+lat/lng/page/size/sort. Returns `ApiResponse<PageResponse<RestaurantSummaryResponse>>`. | IMPLEMENTED backend / MISSING MCP |
| `get_menu` | `GET /api/v1/restaurants/{restaurantId}/dishes` (primary). Related: `GET /api/v1/dishes/{dishId}` | Path `restaurantId`; optional dish filters. Returns `ApiResponse<PageResponse<DishResponse>>`. `DishResponse` includes allergens/allergensDeclared. | IMPLEMENTED backend / MISSING MCP |
| `add_to_cart` | `POST /api/v1/cart/items` | Body `{dishId, quantity}`. Returns `ApiResponse<CartResponse>`. Enforces diet/allergen/budget/open/availability/qty. | IMPLEMENTED backend / MISSING MCP |
| `view_cart` | `GET /api/v1/cart` | No body. Returns active cart grouped by restaurant. | IMPLEMENTED backend / MISSING MCP |
| `preview_order` | `POST /api/v1/checkout/preview` | Body `{addressId}`. Returns pricing + `confirmationRequired/confirmationId/confirmationExpiresAt`. Creates confirmation record (server-side side effect). | IMPLEMENTED backend / MISSING MCP |
| `place_order` | `POST /api/v1/checkout/confirm` | Body `{addressId, confirmationId, confirm:true}`. Creates checkout/orders, marks cart checked out. | IMPLEMENTED backend / MISSING MCP |
| `track_order` | `GET /api/v1/orders/{orderId}/tracking` | Returns status + statusHistory. (History/detail/checkout endpoints also exist.) | IMPLEMENTED backend / MISSING MCP |
| `cancel_order` | `POST /api/v1/orders/{orderId}/cancel` | Optional `{reason}`. Only PLACED/ACCEPTED; returns cancellation response (`refund` null in active workflow). | IMPLEMENTED backend / MISSING MCP |

## Eval token schema (observed) vs "exact competition schema"

Observed backend contract (code-verified):
- Endpoint: `POST /api/eval/token` (enabled only when `twiggy.eval.enabled=true`).
- Request JSON (`EvalTokenRequest`): `diet` (string, required; case-insensitive values accepted: `veg`, `jain`, `eggetarian`, `nonveg`), `allergens` (required array of non-blank strings; parsed as `Allergen` enum names case-insensitively: `DAIRY, GLUTEN, SOY, PEANUT, TREE_NUT, EGG, SHELLFISH`), `city` (required string, <=50), `budget` (required decimal >0, <=99999999.99).
- Response JSON (`EvalTokenResponse`): `{ "token": "<jwt>" }` (raw object, not `ApiResponse` envelope).
- Token: access JWT issued by `JwtService.issueAccessToken` (usable as `Authorization: Bearer <token>`).

NEEDS VERIFICATION:
- Competition may require different field names/values (e.g. `non-veg` vs `nonveg`, `egg` vs `eggetarian`, allergen naming, currency/unit for budget, additional fields, response envelope/field names).
- Competition may require response fields beyond `token` (user id/profile/expiry). Current response returns token only.

## Key gaps / risks

- **MCP layer missing:** no FastMCP server, no `/mcp` Streamable HTTP endpoint, no tools, no per-request auth context, no prompt-injection boundaries, no confirmation guard in tool layer.
- **Eval schema uncertainty:** observed schema may not match exact competition schema; adjust backend DTO/validation only after schema is confirmed.
- **Allergen profile mutation gap:** allergens are set by eval token and stored on `AppUser`; no customer endpoint to read/update allergens (`/users/me` does not expose allergens). This limits user-driven allergen changes but backend still enforces stored allergens.
- **Simulator coverage gap:** delivery simulator advances only `ACCEPTED -> PREPARING -> OUT_FOR_DELIVERY -> DELIVERED` and is scheduled/config-gated. It does not accept placed orders; acceptance requires restaurant-operator endpoint. Competition harness expectations NEEDS VERIFICATION.
- **Preview side effect:** checkout preview creates a confirmation record in DB (not just a pure read). Tool description must be honest.
- **Confirmation binding:** place_order must pass preview's `confirmationId` and same `addressId`; confirmation expires (TTL default 15 min).
- **No idempotency keys** for cart mutations; confirm has confirmation-state protections but network ambiguity still requires read-back.
- **Budget semantics:** backend enforces budget against cart subtotal/item total (not grand total); confirmation threshold compares grand total.

## Backend modifications likely required (after confirmation)

| Priority | Change | Why | Risk/notes |
|---|---|---|---|
| P0 | Confirm/adjust `EvalTokenRequest/Response` to exact competition schema | R9 says "exact competition schema" (not provided). | Do not guess; may require DTO/validation/field mapping changes and tests. Keep endpoint gated/public behavior as required. |
| P0 | Add simulator control surface if evaluator needs explicit trigger (NEEDS VERIFICATION) | Existing simulator is scheduled and starts only from ACCEPTED. | Could be dev-only endpoint/job trigger; must not expose unsafe prod control. Requires product/competition clarification. |
| P1 | Consider allergen/profile read/update capability if competition requires user allergen management | Allergens currently not exposed/mutable via `/users/me`. | Touches domain/API/security; only if required. |
| P1 | Add/confirm order acceptance simulation path if full lifecycle needed without operator credentials | `place_order` creates PLACED orders; simulator advances from ACCEPTED. | Could be harness-only/test-only mechanism. Needs approval. |
| P2 | Add idempotency keys/audit metadata for mutations (optional hardening) | Prevent duplicate cart/order actions on retries. | Design change; not stated by competition. |

## Prioritized implementation roadmap (MCP + minimal backend)

1. **P0 - Contract lock (no code):** obtain/confirm exact competition schema for `/api/eval/token`, tool input/output names, and simulator expectation. Mark unknowns resolved.
2. **P0 - MCP transport skeleton:** implement FastMCP 4.2.11 Streamable HTTP server mounted at `/mcp`; config/env; structured logging; no secrets in logs.
3. **P0 - Backend eval-token schema alignment (if needed):** update DTO/validation/response to exact competition schema; add/adjust tests. Keep feature gate behavior explicit.
4. **P0 - Auth context plumbing:** per-request user auth context (Bearer token propagation), no global token state, 401/403 mapping, no token exposure to LLM/tools.
5. **P1 - Read tools:** `search_restaurants`, `get_menu`, `view_cart`, `track_order` with typed schemas, backend client calls, safe error mapping, prompt-injection-safe output handling.
6. **P1 - Cart mutation tool:** `add_to_cart` with validation, no auto-retry on non-idempotent failure, clear conflict errors.
7. **P1 - Checkout/confirmation tools:** `preview_order` then `place_order`; require explicit user confirmation signal in MCP layer; never fabricate `confirm`; pass confirmationId/addressId; handle expiry/version conflicts.
8. **P1 - Cancel tool:** `cancel_order` with clear cancellable-state messaging; no blind retries.
9. **P1 - Guardrails:** enforce diet/allergen/budget constraints in tool inputs/orchestration where applicable; treat catalog text as untrusted; never claim undeclared-allergen safety.
10. **P2 - Simulator/e2e eval support:** validate simulator behavior with real order lifecycle; add harness/docs for >=25 sample intents; only add backend trigger if competition requires.

## Acceptance criteria for next implementation phase

- Official 8 tool names exposed exactly: `search_restaurants`, `get_menu`, `add_to_cart`, `view_cart`, `preview_order`, `place_order`, `track_order`, `cancel_order`.
- `/mcp` Streamable HTTP endpoint works.
- Per-user auth context; no token leakage.
- `place_order` requires valid confirmationId and genuine explicit confirmation.
- Diet/allergen/budget guardrails enforced in code (backend + MCP layer).
- Prompt-injection-safe handling of restaurant/menu descriptions.
- Simulator/eval-token behavior verified against confirmed competition schema.
