# MCP Integration Risks & Gaps (Phase 3A Audit)

Status: audit-only. Facts are verified against Spring Boot source/docs; items labeled "Recommendation" are design guidance.

## A. Blocking / high-priority gaps

1. **Official competition "8 mandatory MCP tools" spec missing in repo (BLOCKING for contract sign-off).**
   - Evidence: no requirements doc/spec in `MCP-SERVER` except AGENTS/skills/backend docs; `README.md` empty. AGENTS states "Follow verified competition tool contracts" / "Report missing requirements instead of inventing them".
   - Impact: cannot prove tool names/schemas match evaluator expectations.
   - Recommendation: obtain official competition tool list and map 1:1 before implementation.

2. **Checkout confirmation is stateful and mutation-sensitive (HIGH).**
   - Evidence: `CheckoutService.preview` creates `CheckoutConfirmation` (token hash, cart version, address, totals, currency, snapshot hash, TTL from `twiggy.checkout.confirmation-ttl-minutes`, default 15). `placeOrder` validates ownership/expiry/used/address/cart/version/snapshot/totals/currency, locks cart, marks confirmation used, creates checkout/orders, marks cart CHECKED_OUT.
   - Risks: stale confirmation after cart change; expired confirmation; duplicate confirm attempts; user confusion between preview and placement.
   - Recommendation: MCP tool must require explicit user confirmation input and pass `confirmationId`+`addressId` exactly; never auto-confirm; never auto-retry confirm on timeout/5xx without re-reading checkout/order state.

3. **No idempotency key for non-idempotent mutations except confirmation-use path (HIGH).**
   - Evidence: cart add/update/delete/clear and cancel endpoints mutate state; confirm has confirmation record but network uncertainty remains. `CheckoutService.placeOrder` returns existing checkout for already-used confirmation in same user/checkout case; other mutations have no explicit idempotency key.
   - Recommendation: disable automatic retries for POST/PUT/PATCH/DELETE mutations; on ambiguous failure, read back state (`get_cart`, `get_checkout`/order history) before retrying.

## B. Contract / schema risks

4. **CheckoutItemPreviewResponse was undocumented in API_CONTRACTS prose but is now resolved (RESOLVED).**
   - Evidence: `checkout/dto/response/CheckoutItemPreviewResponse.java` = `dishId,dishName,quantity,unitPrice,lineTotal`.
   - Note: differs from cart item shape (`itemId,dishId,dishName,quantity,unitPrice,subtotal`) and has no `cartItemId`.

5. **Money/decimal and enum serialization assumptions.**
   - Evidence: DTOs use `BigDecimal` for money/rating/lat/lng; enums include `DietType`, `VegType`, `Allergen`, `CartStatus`, `OrderStatus` etc.
   - Risk: MCP schema/JSON serialization may coerce decimals/floats incorrectly or reject enum case.
   - Recommendation: use string/Decimal-safe parsing in Pydantic models and preserve backend enum values.

6. **Allergen model is conservative but incomplete (MEDIUM).**
   - Evidence: `DishEligibilityValidator` blocks when user has allergens and dish has no declared allergens ("Dish allergen information is unavailable..."); `DishResponse` Javadoc says `allergensDeclared=false` means unknown/undeclared, not safe; true is not completeness guarantee.
   - Risk: MCP could over-claim safety.
   - Recommendation: surface `allergensDeclared` and allergens; never say "allergen-free/safe" unless backend guarantees (it does not).

7. **User allergen visibility/update gap (MEDIUM).**
   - Evidence: allergens stored on `AppUser` and set by eval token (`EvalTokenService`); `/api/v1/users/me` response/update DTOs do not include allergens (`CurrentUserResponse`, `UpdateUserProfileRequest`).
   - Impact: MCP cannot inspect or correct user allergens via normal profile endpoints.
   - Recommendation: treat allergen profile as backend-controlled; report limitation; do not invent endpoint.

8. **Address/coordinates requirements for ETA (LOW/MEDIUM).**
   - Evidence: restaurant search `maxEtaMinutes` requires lat/lng (`RestaurantService.search` / `RestaurantSearchRequest` validation). No geocoding endpoint.
   - Impact: ETA-aware tool needs caller-provided coordinates.
   - Recommendation: make lat/lng optional inputs explicit; omit ETA filter when unavailable.

## C. Auth / isolation risks

9. **Token lifecycle handling.**
   - Evidence: access JWT stateless; refresh token rotation with reuse detection and family revocation; logout revokes family (`AUTHENTICATION.md`, auth services). SecurityConfig returns 401 "Authentication required" for missing/invalid auth.
   - Risk: expired access token during multi-step flow (search->cart->preview->confirm).
   - Recommendation: refresh on 401 for idempotent reads; for confirm/cancel/add-cart mutations, handle carefully (no blind replay).

10. **Multi-user context bleed (HIGH if mishandled).**
    - Evidence: identity derived only from JWT `sub` via `CurrentUserService`.
    - Risk: shared HTTP client/auth header or cached confirmation/cart IDs across users.
    - Recommendation: per-request auth context object; no global token; no mutable shared session state; include isolation tests.

11. **Operator/admin/eval endpoint exposure risk.**
    - Evidence: `/api/eval/token` public when enabled; `/api/v1/restaurants/{restaurantId}/orders/**` operator-only; no admin-specific routes seen but roles include ADMIN.
    - Recommendation: allowlist customer tools/endpoints; denylist operator/eval/admin paths.

## D. Behavioral / product risks

12. **Preview creates server-side confirmation records (side effect).**
    - Evidence: `CheckoutService.preview` saves `CheckoutConfirmation` every preview.
    - Risk: preview is not read-only on server (DB write). MCP description must not imply "no side effects" beyond order placement.
    - Recommendation: document as "calculates preview and issues confirmation token"; still not order placement.

13. **Budget enforced on item total/subtotal, not grand total (VERIFIED behavior).**
    - Evidence: `CartService.validateBudget` uses cart subtotal; `CheckoutService.validateBudget` uses `calculation.itemTotal()`; confirmation threshold compares `grandTotal` to `confirmationThreshold`.
    - Risk: user budget may pass item-total check but grand total (delivery+tax) exceeds mental budget.
    - Recommendation: expose all totals clearly; do not claim "within budget" beyond backend rule.

14. **Cancellation/refund semantics are narrow.**
    - Evidence: customer cancel only PLACED/ACCEPTED (`OrderStatusPolicy`/`RefundService`); active refund workflow no-op, refund responses null (`BACKEND_CAPABILITIES`, `RefundService`).
    - Risk: user expects refunds/cancellation at later states.
    - Recommendation: tool descriptions must state cancellable statuses and that refunds are not created in active workflow.

15. **Restaurant open-state is time-dependent.**
    - Evidence: `RestaurantOpenStatusCalculator.isOpenNow` used in search/eligibility.
    - Risk: results change between search and cart add.
    - Recommendation: handle 409 "Restaurant is currently closed" as normal business conflict.

16. **Error envelope/status mapping is consistent but must be preserved.**
    - Evidence: `GlobalExceptionHandler` maps validation->400, auth->401/403, not found->404, conflicts/business->409, unexpected->500; security entrypoint returns 401 `Authentication required`.
    - Recommendation: map to MCP-safe errors without leaking internals; keep field-level validation errors when useful.

## E. Missing backend capabilities relevant to MCP

(Verified/observed)
- No allergen read/update user endpoint.
- No payment capture/gateway flow; payment status NOT_REQUIRED.
- No idempotency keys for cart mutations.
- No geocoding endpoint.
- No order modification after placement (only cancel path).
- No explicit "confirm preview" read endpoint (confirmation is created by preview and consumed by confirm).

## F. Suggested acceptance criteria before implementation

- Competition tool list obtained and mapped 1:1 (or gap formally accepted).
- Per-tool contract table approved with exact backend endpoint, schema, auth, idempotency, and error mapping.
- Checkout confirm requires explicit confirmation flag and confirmationId handling.
- No token/userId in tool inputs/outputs.
- Tests planned for: auth 401/403, cross-user isolation, cart eligibility 409s, preview/confirm expiry/version mismatch, cancel invalid state.
