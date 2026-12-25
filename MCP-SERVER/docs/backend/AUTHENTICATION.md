# Authentication & Authorization

Verified against `SecurityConfig`, `JwtAuthenticationFilter`, `JwtService`, `JwtConfig`, `JwtProperties`, `CurrentUserService`, auth services/controllers, and `application.yml`.

## JWT Authentication Flow

Source: `src/main/java/com/twiggy/genie/security/SecurityConfig.java`, `JwtAuthenticationFilter.java`, `JwtService.java`.

1. Client registers (`POST /api/v1/auth/register`) or logs in (`POST /api/v1/auth/login`).
2. Login verifies email/password and ACTIVE account status, then returns:
   - `accessToken` (signed JWT)
   - `refreshToken` (opaque token)
   - `tokenType` = `Bearer`
   - `expiresIn` (seconds)
3. Client sends protected requests with `Authorization: Bearer <accessToken>`.
4. `JwtAuthenticationFilter` (OncePerRequestFilter) extracts Bearer token, decodes/validates it via `JwtDecoder`, extracts `sub` as UUID and `roles` claim, and sets `UsernamePasswordAuthenticationToken` with principal = user UUID and authorities from roles.
5. Controllers/services obtain current user via `CurrentUserService.requireUserId()` (reads UUID principal from SecurityContext).

## Token Details

- Signing: HS256 (`JwtConfig`, `JwtService`).
- Secret: `twiggy.security.jwt.secret` / `JWT_SECRET`, must be Base64 and decode to at least 32 bytes. Missing/invalid/short secret fails application startup.
- Claims set by `JwtService.issueAccessToken`: `iss`, `sub` (user UUID), `iat`, `exp`, `jti` (random UUID), `roles` (sorted role names).
- Access token expiry: `twiggy.security.jwt.access-token-expiration` (`JWT_ACCESS_TOKEN_EXPIRATION`, default `15m`).
- Refresh token expiry: `twiggy.security.jwt.refresh-token-expiration` (`JWT_REFRESH_TOKEN_EXPIRATION`, default `7d`).
- Issuer validation: decoder validates issuer (`twiggy.security.jwt.issuer`, default `twiggy-genie`).
- Role claim validation: filter accepts only `ROLE_CUSTOMER` and `ROLE_ADMIN`; missing/invalid/unsupported role claim rejects token.

## Evaluation Token Endpoint

Source: `EvalTokenController`, `EvalTokenService`, `SecurityConfig`, `application.yml`.

- Endpoint: `POST /api/eval/token`.
- Enabled only when `twiggy.eval.enabled=true` (`EVAL_TOKEN_ENABLED`, default false). Controller is conditionally loaded and security permitAll is only configured when enabled.
- Public (no bearer token required) when enabled.
- Creates a new eval customer account + profile and returns `{ "token": "<access JWT>" }` (no refresh token).
- Intended for development/evaluation environments only; config comment states "Explicitly enable only in development/evaluation environments".

## User Identity Propagation

- JWT subject (`sub`) is the canonical user identity (UUID).
- `JwtAuthenticationFilter` sets authenticated principal to UUID.
- `CurrentUserService` exposes `userId()` / `requireUserId()`; it does not query DB.
- Services use `requireUserId()` and query user-owned resources by user ID (addresses, cart, orders, checkouts, refunds). This enforces user isolation at service/repository layer.
- Public registration always assigns `ROLE_CUSTOMER`; request cannot supply role.

## Expiration / Session Behavior

- Access token: stateless JWT; expires per configured access-token expiration. No server-side access-token revocation mechanism observed.
- Refresh token: opaque token persisted as hash; rotation on refresh. Reuse detection revokes token family. Logout revokes token family owning presented refresh token (requires token ownership by authenticated user).
- Refresh/logout operations lock token/family rows for consistency (see `RefreshTokenService`).

## Role-Based Authorization

Source: `SecurityConfig`, `UserRole`, `RestaurantRepository.isOperatorForRestaurant`, `RestaurantOrderService`.

- Roles: `ROLE_CUSTOMER`, `ROLE_ADMIN`.
- Security config currently enforces authentication, not role-specific route rules (all non-permitAll endpoints require authenticated user). No admin-only endpoint annotations were observed in scanned controllers.
- Restaurant order management uses resource-level authorization: user must be an operator in `restaurant_operators` mapping; otherwise 403 `Restaurant access denied`.
- Public permitAll endpoints: `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `/actuator/health/**`, and `POST /api/eval/token` only when eval enabled.

## CORS / Transport Security Notes

- CSRF disabled (stateless API). Sessions stateless.
- CORS allows only explicitly configured origins from `twiggy.security.cors.allowed-origins` (comma-separated); no wildcard support. Allowed methods: GET,POST,PUT,PATCH,DELETE,OPTIONS. Allowed headers: Authorization, Content-Type, Accept. Credentials false.
- No secrets/tokens are logged by JWT filter (logs only exception class on rejected token).

## MCP Integration Requirements (derived)

- MCP server must treat backend as auth authority: obtain JWT via login or eval token flow (eval only in enabled environments).
- Send `Authorization: Bearer <accessToken>` on every protected backend call.
- Never accept end-user-supplied user IDs for user-scoped operations; rely on backend token identity.
- Handle 401 by re-authenticating/refreshing token; handle 403 as authorization/ownership/policy denial.
- Do not expose JWT secret, refresh tokens, password hashes, or internal token hashes.
- Prefer least-privilege: customer-facing MCP tools should use customer tokens and avoid restaurant-operator/admin-only operations unless explicitly authorized.
