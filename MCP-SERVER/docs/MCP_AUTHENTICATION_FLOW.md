# MCP Authentication & User Isolation Flow (Phase 3A Audit)

Status: audit-only, verified against Spring Boot source + backend docs. No code changes.

## 1) Verified backend auth model

Sources: `security/SecurityConfig.java`, `security/JwtAuthenticationFilter.java`, `security/JwtService.java` (referenced), `security/CurrentUserService.java`, `auth/controller/AuthController.java`, `auth/service/*`, `docs/backend/AUTHENTICATION.md`.

- **Transport auth:** `Authorization: Bearer <accessToken>` on protected endpoints.
- **Protected by default:** `SecurityConfig.securityFilterChain` permits only `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `/actuator/health/**`, and (only when `twiggy.eval.enabled=true`) `POST /api/eval/token`; `anyRequest().authenticated()`.
- **Stateless:** CSRF disabled, `SessionCreationPolicy.STATELESS`, no form/http-basic/logout.
- **JWT validation:** `JwtAuthenticationFilter` extracts Bearer token, `jwtDecoder.decode(token)` validates signature/expiry/issuer (per docs/JwtService config). Rejected token -> SecurityContext cleared, request continues unauthenticated (no token details logged; debug logs exception class only).
- **Identity claim:** `sub` is required UUID (`extractUserId`); missing/invalid -> token rejected.
- **Role claim:** `roles` must be a non-empty list containing only supported roles `ROLE_CUSTOMER`, `ROLE_ADMIN`; otherwise rejected (`extractAuthorities`). Filter sets `UsernamePasswordAuthenticationToken(principal=userId UUID, authorities=roles)`.
- **No server-side access-token revocation observed** (stateless JWT). Refresh tokens are opaque, stored hashed, rotated; reuse detection revokes family (docs/backend/AUTHENTICATION.md, RefreshTokenService).

## 2) User isolation (verified)

Sources: `CurrentUserService.java`, controllers/services pattern.

- `CurrentUserService.requireUserId()` reads UUID principal from `SecurityContextHolder`; **no DB lookup** and no client-supplied user ID.
- Controllers pass `currentUserService.requireUserId()` to services (examples: `CheckoutController.preview/confirm`, `CartController` all methods, `OrderController` all methods, `UserController`/`DeliveryAddressController` per API contracts).
- Repositories/services scope by user ID (docs/backend/AUTHENTICATION.md: addresses/cart/orders/checkouts/refunds queried by user ID). Non-owned resources typically surface as 404/not found (backend contracts).
- **Restaurant operator isolation is separate:** `/api/v1/restaurants/{restaurantId}/orders/**` requires authenticated user AND operator mapping (`restaurant_operators`), else 403. This is not customer isolation; it's a different authorization plane.

## 3) MCP authentication flow (recommended design; must follow security rules)

This is a design recommendation to satisfy AGENTS/security skill. It is not backend behavior.

### Token acquisition (upstream of MCP tool calls)
1. MCP runtime obtains a customer access token by calling `POST /api/v1/auth/login` (or eval token only in explicitly enabled eval environments) using deployment-controlled credentials. 
2. Runtime stores access+refresh tokens in a **server-side, request/user-scoped secret store** (not LLM context, not global mutable singleton).
3. For each MCP tool invocation, runtime resolves the correct user/session auth context and injects `Authorization: Bearer <accessToken>` into the Spring Boot client.

### Per-request propagation
- Create an HTTPX client/request with per-call Authorization header (or per-request client wrapper) — never a shared mutable "current token".
- Propagate correlation/request IDs only if safe; do not propagate secrets.
- On 401 from backend: attempt one refresh flow (`POST /api/v1/auth/refresh`) using that same user's refresh token; on success retry the original request **only if idempotent/read**. For non-idempotent mutations, do not auto-retry blindly; return actionable auth error.
- On refresh failure/reuse/ownership error: require re-authentication.

### Tool boundary rules
- MCP tools must **not** accept `userId`, raw JWT, refresh token, or Authorization header as tool arguments for normal customer operations.
- MCP tools must **not** return JWTs, refresh tokens, password hashes, or secrets.
- If multi-tenant: tool execution context must bind to a single authenticated principal; concurrent calls must not share token state.

## 4) Customer isolation requirements for MCP

| Risk | Required control (recommendation) | Backend evidence |
|---|---|---|
| Cross-user data leakage | One auth context per user/session; no shared token; no userId override inputs | `CurrentUserService` uses SecurityContext principal only. |
| Wrong-user order/cart mutation | Never cache cart/checkout IDs across users; always use current token | Cart/checkout/order services require `userId` from controller/current user. |
| Privilege escalation | Do not expose operator/admin endpoints/tools | `SecurityConfig` + operator checks; AGENTS forbids operator/admin tools. |
| Eval token misuse | Only use `/api/eval/token` in controlled eval when explicitly enabled; never expose as tool | `EvalTokenController` conditional on `twiggy.eval.enabled`; SecurityConfig permitAll only then. |
| Token leakage in logs/errors | Redact `Authorization`, tokens, passwords; structured logs only | Jwt filter logs only exception class; AGENTS requires no auth header logging. |

## 5) Auth-related error handling (verified backend behavior)

Sources: `SecurityConfig`, `GlobalExceptionHandler`, `docs/backend/ERROR_HANDLING.md`.

- Missing/invalid/malformed bearer on protected endpoint: **401** `{"success":false,"message":"Authentication required"}` (security entry point).
- Invalid login credentials: **401** (`InvalidCredentialsException`).
- Invalid/expired/reused refresh token: **401**.
- Inactive account (login/refresh): **403** (`AccountUnavailableException`).
- Refresh token not owned by authenticated user: **403** (`RefreshTokenOwnershipException`).
- Access denied / operator check failure: **403** `"Access denied"`.
- JWT filter rejects bad tokens by clearing context; request then fails at security layer as unauthenticated.

## 6) Open questions / gaps

- No explicit backend token introspection endpoint besides using JWT on protected APIs.
- No user/session management endpoints beyond register/login/refresh/logout.
- No scope/permission model beyond roles; customer access is enforced by identity + service ownership checks.
- CORS is configured only for `/api/**` origins allowlist; MCP server-to-backend calls are server-side (not browser CORS), but deployment must still use HTTPS and trusted network paths.

## 7) Eval token endpoint schema (Phase 3B observed; competition schema NEEDS VERIFICATION)

Source: `auth/controller/EvalTokenController.java`, `auth/dto/EvalTokenRequest.java`, `auth/dto/EvalTokenResponse.java`, `auth/service/EvalTokenService.java`, `security/SecurityConfig.java`, `application.yml`.

- **Endpoint:** `POST /api/eval/token` (feature-gated: `twiggy.eval.enabled=true`; permitAll only when enabled).
- **Observed request:** `{ "diet": "veg|jain|eggetarian|nonveg" (case-insensitive), "allergens": ["PEANUT"|...], "city": "string", "budget": number>0 }`.
- **Observed response:** `{ "token": "<access-jwt>" }` (raw JSON, not `ApiResponse` envelope).
- **Observed behavior:** creates a fresh ACTIVE `ROLE_CUSTOMER` user + profile (diet/city/budget, `confirmationThreshold=2000.00`), stores allergens on user, returns usable bearer access JWT.
- **NEEDS VERIFICATION:** exact competition field names/values/response shape were not provided in repo; do not assume this matches without confirmation.
