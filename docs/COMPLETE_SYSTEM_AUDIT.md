# Twiggy Genie — Complete System Audit (Phase 1)

Date: 2026-12-27 (local workspace audit)
Scope: `Twiggy-Genie-Backend` (Spring Boot), `MCP-SERVER`, `GENIE-AGENT/GENIE-AGENT-BACKEND`, `GENIE-AGENT/GENIE-AGENT-FRONTEND`, dataset, tests, configs.  
Method: read-only code inspection + targeted/full automated tests. No dataset/prod DB mutation, no real orders, no deploy.

## 1. End-to-end flow traced
Frontend (`GENIE-AGENT-FRONTEND/src/lib/api/*`, stores, chat components) → Genie API (`GENIE-AGENT-BACKEND/src/genie_agent/api/routes/chat.py`) → `services/chat_service.py` (session->Spring access token) → LangGraph (`agent/graph.py`, `nodes/understand.py/execute_tools.py/respond.py`) → MCP client (`mcp/client.py`) → MCP server (`MCP-SERVER/src/mcp_server/server/app.py`, tools/services) with bearer auth (`services/auth_context.py`) → Spring Boot REST (`/api/v1/**`) → PostgreSQL/JPA → structured MCP result → Genie structured blocks/response → frontend rendering.

## 2. Dataset inspection (official dataset)
Source: `Twiggy-Genie-Backend/data/twiggy_genie_v1/restaurants.csv`, `dishes.csv` (read-only).
- Restaurants: 120 (20 each in Bengaluru, Chennai, Delhi, Hyderabad, Mumbai, Pune).
- Dishes: 3000 (`veg=2032`, `nonveg=775`, `egg=193`), `jain_friendly` present.
- Bengaluru: 395 veg dishes, 305 veg dishes under ₹300, across 20 restaurants. Hyderabad has veg dishes across 20 restaurants.
- Dataset files unchanged; not modified.

## 3. Compliance matrix (evidence-based)

| Requirement | Status | Evidence / notes |
|---|---|---|
| M1 Auth/profile/isolation | PASS (code/tests) / PARTIAL (live E2E unverified) | Spring Boot auth/JWT/refresh/logout/profile/address/diet/allergen/budget; controllers use `CurrentUserService.requireUserId()`; cart/order/checkout scoped by user. Eval token contract implemented (`/api/eval/token`, diet veg/jain/eggetarian/nonveg, fresh user+profile, returns `{token}`) verified by `EvalTokenIntegrationTest` (13 pass) and full suite. No password/identity authority in Genie/MCP. |
| M2 Commerce API | PASS (core) / PARTIAL | Search filters incl city/cuisine/veg/priceBand/minRating/isOpen/maxEtaMinutes+lat/lng (`RestaurantSearchRequest/Repository/Service`). Veg filter means "has available VEG dish" (exists query), not exclusively veg. ETA = `ceil(prep + distanceKm/20*60)` (hardcoded speed/default prep). Closed-restaurant/open-hours enforced in search/cart/checkout. Budget/eligibility/pricing/confirmation enforced server-side. Order lifecycle/history/tracking/cancel/simulator present; simulator disabled by default config. |
| M3 MCP server | PASS (code/tests) | Streamable HTTP MCP (`/mcp`), bearer auth per request, 8 required tools + 12 additive tools (20 total). Typed schemas, validation, structured errors, backend bearer forwarding. `preview_order`/`place_order` require backend confirmation; backend validates user/cart/version/snapshot/expiry/single-use. MCP suite 381 pass. |
| M4 Genie agent | PARTIAL | Graph/intent/slots/tool orchestration present. Fixed: veg flag mapping, city alias normalization, no dish-query->restaurant-name misuse, empty-result filter explanation. Remaining: no structured pending-search-clarification action; stale order confirmation can consume unrelated "yes"; limited filter extraction (cuisine/price/rating/ETA/open not fully modeled); dish-level "healthy under budget" needs menu-level strategy. |
| M5 Guardrails | PASS (core) / PARTIAL | Backend: `DishEligibilityValidator` enforces diet + allergen conflicts + undeclared allergens unsafe + closed/unavailable. Checkout/cart/order ownership and confirmation validated. Agent: P0-A untrusted content boundaries/sanitization, allergy/diet guards, explicit confirmation, deterministic allergy menu filtering for allergy-specific requests. Prompt-injection tests present. |
| M6 Evaluation | FAIL | No >=25-intent reproducible end-to-end evaluation harness/metrics artifact in repo. |
| G1 Streaming/tool trace | UNVERIFIED | Frontend/API code exists; not live-verified in this run. |
| G2 Preference memory | PARTIAL | Profile/allergy slots exist; not fully live-verified. |
| G3 Live tracking | PARTIAL (code) | Tracking endpoints/tools/UI present; simulator config-dependent. |
| Address management | PASS (code/tests) / PARTIAL (live) | Address MCP tools/backend/frontend flows present; recent frontend empty/delete/CTA fixes applied. |
| Engineering/security | PARTIAL | No auth bypass found; JWT stateless; confirmation backend-enforced; secrets not logged by inspected MCP logging. Rate-limit/CORS/deployment not fully verified. |

## 4. Confirmed defects (key)

### F-M4-001 (P1, FIXED) Discovery filter loss/misuse
- Root cause: `agent/nodes/understand.py` sent only city/name for discovery; mapped `dish_name` to restaurant `name`; ignored veg/cuisine/price/rating/open/ETA.
- Fix: normalized cities/aliases; pass `veg` for veg/jain/vegetarian cues; do not map dish query to restaurant name; pass cuisine when present; improved clarification.

### F-M4-002 (P1, FIXED) City normalization gaps
- Root cause: hardcoded 6-city fallback only; Bangalore/Hydrabad/Bombay/Madras variants missed.
- Fix: alias normalization map.

### F-M4-003 (P2, FIXED) Empty result explanation generic
- Root cause: `execute_tools.py` returned generic no-results text.
- Fix: include applied filters.

### F-M4-004 (P1, OPEN) Stale order confirmation hijacks unrelated "yes"
- Root cause: `understand.py` treats explicit confirmation as order placement whenever `pending_confirmation.status==AWAITING_USER_CONFIRMATION`, even if "yes" was for unrelated clarification (e.g. discovery/city confirmation). No structured pending-search-clarification state.
- Impact: can route to `place_order` attempt / unrelated confirmation flow.
- Required fix: only accept order confirmation when pending action is order-confirmation (and no other pending clarification/action owns the turn), or require order-specific explicit confirmation when ambiguous context.

### F-M6-001 (P1, OPEN) Missing evaluation harness
- No reproducible >=25-intent eval runner/metrics.

### F-M2-001 (P2, OPEN) ETA hardcoded/not exposed
- `RestaurantService` hardcodes 20 km/h and default 30 min prep; ETA not returned.

### F-M2-002 (P2, OPEN) Simulator disabled by default
- `DeliverySimulationJob` default disabled.

## 5. Security findings
- P0-A prompt-injection defenses present (`guardrails/untrusted_content.py`, prompt boundaries, tests). Catalog data treated as untrusted.
- Allergen enforcement: backend + agent guardrails; undeclared allergens treated unsafe. Deterministic allergy menu filtering added for allergy-specific requests.
- Confirmation IDs backend-generated/validated (user/cart/version/snapshot/expiry/single-use).
- No auth bypass found. Stateless JWT has no password-version invalidation (design limitation).

## 6. Tests run (actual)
- Spring Boot: `./mvnw -o test` PASS (223 tests, BUILD SUCCESS).
- MCP: `uv run pytest -q` PASS (381 tests).
- Genie: `uv run pytest -q` PASS (197 tests after fixes).
- Frontend: typecheck PASS, lint PASS, tests PASS (46 tests).

## 7. Not live-verified
- Real MCP Inspector session.
- Live two-account UI E2E across running services.
- Deployment/public MCP.
- 25+ intent live evaluation run.
