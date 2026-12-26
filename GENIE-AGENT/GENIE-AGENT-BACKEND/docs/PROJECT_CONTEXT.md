# Project Context (Discovered)

This document captures the architecture and integration contracts discovered by inspecting
`../MCP-SERVER/`, `../Twiggy-Genie-Backend/`, and root `IndiaAiOpen/` on 2026-03-13.

## Scope / boundaries

- **Twiggy-Genie-Backend** (Spring Boot) is the source of truth for users, restaurants, dishes,
  carts, checkout, orders, confirmations, pricing, eligibility, and authorization.
- **MCP-SERVER** (Python/FastMCP) is a separate remote MCP application that exposes verified
  backend capabilities as MCP tools over Streamable HTTP. It calls Spring Boot over HTTP.
- **GENIE-AGENT-BACKEND** (this project) is the AI chatbot backend. It must connect to
  MCP-SERVER via MCP protocol and orchestrate conversation/tool use. It must not import
  MCP-SERVER Python modules and must not duplicate Spring Boot business logic.

## MCP-SERVER (verified)

### Runtime / transport
- Python 3.12, uv, FastMCP (>=4.2.11), httpx, pydantic-settings.
- Entry point: `mcp_server.main:main` -> runs FastMCP with `transport="http"` (Streamable HTTP).
- Default bind/path (from `MCP_` env settings): `127.0.0.1:8000/mcp`.
- Settings (`MCP_` prefix): `MCP_HOST`, `MCP_PORT`, `MCP_PATH` (default `/mcp`),
  `MCP_STATELESS_HTTP` (default false), `MCP_JSON_RESPONSE` (default false), `MCP_LOG_LEVEL`,
  `MCP_BACKEND_BASE_URL` (default `http://127.0.0.1:8080`), timeout/pool settings.

### Auth propagation (critical)
- MCP server expects `Authorization: Bearer <JWT>` on incoming MCP HTTP requests.
- `AuthContextMiddleware` extracts bearer token using `get_http_headers(include={"authorization"})`
  and stores it in a request-scoped ContextVar (`services/auth_context.py`).
- Tools/services require current bearer token and pass it per backend request; token is not a tool
  argument and is never logged/exposed.
- Missing/invalid Authorization -> ToolError ("Authentication required..." / invalid header).

### Backend client behavior
- `BackendApiClient` uses async httpx with per-request `Authorization` header.
- Maps backend HTTP errors to safe `ToolError`s; 5xx details are hidden.
- No automatic retries for non-idempotent mutations.

### MCP tools exposed (verified by tool registration)

Mandatory competition tools:
- `search_restaurants` (GET `/api/v1/restaurants`)
- `get_menu` (GET `/api/v1/restaurants/{restaurantId}/dishes`)
- `add_to_cart` (POST `/api/v1/cart/items`, mutation)
- `view_cart` (GET `/api/v1/cart`)
- `preview_order` (POST `/api/v1/checkout/preview`, mutation; creates confirmation record)
- `place_order` (POST `/api/v1/checkout/confirm`, mutation; requires confirmationId + confirm)
- `track_order` (GET `/api/v1/orders/{orderId}/tracking`)
- `cancel_order` (POST `/api/v1/orders/{orderId}/cancel`, mutation)

Additional customer-safe tools (also implemented):
- `get_restaurant_details`
- `get_current_user`, `update_preferences` (mutation; requires confirmUpdate)
- `list_addresses`, `create_address`, `update_address`, `set_default_address` (mutations except list)
- `get_allergy_profile`, `update_allergy_profile` (mutation; requires confirmUpdate)
- `list_orders`, `get_order_details`

Not exposed as customer MCP tools: auth endpoints, eval token, operator/admin endpoints, refunds.

### Safety patterns in MCP server
- Tool descriptions instruct LLM to treat catalog/user text as untrusted data.
- No userId/token tool args. Backend enforces ownership.
- Mutations are not retried automatically.
- `update_preferences` and `update_allergy_profile` require explicit confirmation flags.
- `allergensDeclared=false` means unknown/undeclared, not safe.

## Twiggy-Genie-Backend (verified)

### API conventions
- Base prefix `/api/v1`; eval endpoint is exactly `POST /api/eval/token`.
- Success envelope: `{"success":true,"message":...,"data":...}` (most endpoints).
- Error envelope: `{"success":false,"message":...,"errors":{...}}`.
- Auth: Bearer JWT; protected endpoints require authenticated user. Identity from JWT subject.
- Pagination: `page` default 0, `size` default 20 (max 50 on list endpoints).

### Key contracts (selected)
- `POST /api/eval/token` (feature-gated): accepts `{diet, allergens, city, budget}` (observed
  backend schema) and returns `{ "token": "<jwt>" }` for a fresh ACTIVE customer user.
- Restaurants: `GET /api/v1/restaurants` filters include name/city/cuisine/minRating/priceBand/
  isOpen/veg/maxEtaMinutes/lat/lng/page/size/sort; returns `PageResponse<RestaurantSummaryResponse>`.
- Dishes: `GET /api/v1/restaurants/{restaurantId}/dishes` filters include name/vegType/jainFriendly/
  allergens/excludeAllergens/minPrice/maxPrice/spiceLevel/isAvailable/page/size/sort.
- Cart: `GET /api/v1/cart`; `POST /api/v1/cart/items` `{dishId, quantity 1..999}`; update/delete item.
- Checkout preview: `POST /api/v1/checkout/preview` `{addressId}` returns pricing + confirmationId +
  confirmationRequired + confirmationExpiresAt. Creates confirmation record (mutation side effect).
- Place order: `POST /api/v1/checkout/confirm` `{addressId, confirmationId, confirm:true}`.
  Backend validates confirmation ownership/expiry/unused/address/cart/version/snapshot/totals.
- Orders: list `GET /api/v1/orders` (checkout-grouped), detail `GET /api/v1/orders/{orderId}`,
  tracking `GET /api/v1/orders/{orderId}/tracking`, cancel `POST /api/v1/orders/{orderId}/cancel`.
- User: `GET/PUT /api/v1/users/me`; allergies `GET/PUT /api/v1/users/me/allergies` (PUT is full
  replacement; empty list clears). Addresses CRUD under `/api/v1/users/me/addresses`.

### Business/safety rules
- Backend enforces diet/allergen/budget/restaurant-open/dish-availability checks.
- Budget is enforced against cart subtotal (profile `budgetLimit` when set).
- Confirmation threshold stored on profile (default 2000.00); preview returns `confirmationRequired`.
- Confirmation is single-use, time-limited, cart-version/snapshot bound.
- Customer cancellation allowed only for PLACED/ACCEPTED.
- Operator/admin endpoints exist but are not customer tools.

## Open questions / needs verification

1. **Genie Agent auth model:** how end-user JWT is provided to Genie Agent (Bearer header to
   chat API, session bootstrap, or evaluator-provided token). Must support per-user MCP calls.
2. **Competition/evaluator chat contract:** exact request/response schema for Genie Agent chat
   endpoint(s) is not defined in inspected repos; design must be adaptable.
3. **LLM provider/model:** must remain configurable; no single provider hardcoded.
4. **MCP tool schema details:** exact input/output JSON schemas should be sourced from MCP server
   tool definitions at runtime (tool discovery) where possible.
5. **Streaming:** whether chat responses should be SSE/streamed; FastAPI supports it but contract
   needs confirmation.
6. **Conversation store deployment:** PostgreSQL connection/DB lifecycle for LangGraph checkpoints.
7. **Eval token schema mismatch risk:** backend eval endpoint uses observed schema (`diet`, etc.);
   competition spec should be re-verified before evaluation harness integration.
