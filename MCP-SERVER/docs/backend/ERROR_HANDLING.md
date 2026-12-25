# Error Handling

Verified against `GlobalExceptionHandler`, `ApiErrorResponse`, `SecurityConfig`, and exception usages.

## Backend Error Response Structure

Source: `src/main/java/com/twiggy/genie/dto/response/ApiErrorResponse.java`, `GlobalExceptionHandler.java`.

Standard error body:

```json
{
  "success": false,
  "message": "...",
  "errors": {
    "field": "message"
  }
}
```

- `errors` is omitted when empty.
- Validation failures use `ApiErrorResponse.validation("Validation failed", errors)`.
- Most business/security errors use `ApiErrorResponse.error(message)`.

Security filter-level errors (from `SecurityConfig`) also use `ApiErrorResponse`:
- 401: `"Authentication required"`
- 403: `"Access denied"`

## Status Code Mapping (observed)

Source: `GlobalExceptionHandler`.

| Condition | Status | Message behavior |
|---|---:|---|
| Bean validation (`MethodArgumentNotValidException`) | 400 | `"Validation failed"` + field errors |
| Malformed JSON/body (`HttpMessageNotReadableException`) | 400 | `"Malformed request body"` |
| Invalid registration (`InvalidRegistrationException`) | 400 | Exception message |
| Payment verification (`PaymentVerificationException`) | 400 | Exception message |
| Invalid address (`InvalidAddressException`) | 400 | Exception message |
| Type mismatch (`MethodArgumentTypeMismatchException`) | 400 | `"Invalid value for parameter '<name>'"` |
| Missing request param (`MissingServletRequestParameterException`) | 400 | `"Missing required parameter: <name>"` |
| Invalid search parameter (`InvalidSearchParameterException`) | 400 | Exception message |
| Invalid credentials (`InvalidCredentialsException`) | 401 | Exception message |
| Invalid refresh token / reuse (`InvalidRefreshTokenException`, `RefreshTokenReuseException`) | 401 | Exception message |
| Account unavailable (`AccountUnavailableException`) | 403 | Exception message |
| Refresh token ownership (`RefreshTokenOwnershipException`) | 403 | Exception message |
| Spring access denied (`AccessDeniedException`) | 403 | `"Access denied"` |
| Not found resource (`NoResourceFoundException`) | 404 | `"Resource not found"` |
| Domain not found (restaurant/dish/user/profile/address/order/checkout/payment/refund/cart item) | 404 | Exception message (usually generic) |
| Duplicate email (`DuplicateEmailException`) | 409 | Exception message |
| Data integrity violation (`DataIntegrityViolationException`) | 409 | `"The request conflicts with existing data"` (details logged server-side) |
| Checkout/order state conflicts (`CheckoutConflictException`, `InvalidOrderStateException`) | 409 | Exception message |
| Payment/refund conflicts (`PaymentConflictException`, `RefundConflictException`) | 409 | Exception message |
| Cart conflicts/business (`CartBusinessException`, `CartConflictException`) | 409 | Exception message |
| Optimistic lock (`ObjectOptimisticLockingFailureException`) | 409 | `"The resource was modified concurrently. Please retry."` |
| Method not allowed | 405 | `"HTTP method not allowed"` |
| Unsupported media type | 415 | `"Unsupported content type"` |
| Not acceptable | 406 | `"Requested response type is not available"` |
| Unexpected exception | 500 | `"An unexpected error occurred"` (stack logged) |

## Validation Errors

Examples of validation surfaces (from DTO annotations): required fields, email format, password policy, max lengths, numeric ranges, enum parsing in services, lat/lng pairing, pagination bounds, sort field validation.

Response shape:

```json
{
  "success": false,
  "message": "Validation failed",
  "errors": {
    "email": "Email must be a valid address"
  }
}
```

## Authentication / Authorization Errors

- Missing/invalid/malformed bearer token on protected route: 401 from security entry point (`Authentication required`).
- Invalid login credentials: 401 `InvalidCredentialsException`.
- Invalid/expired/reused refresh token: 401.
- Inactive account on login/refresh: 403 `AccountUnavailableException`.
- Refresh token not owned by authenticated user: 403.
- Restaurant operator check failure: 403 `Access denied` (`AccessDeniedException` handled by global handler).

## Business Rule Violations

Returned as 400/404/409 depending on type:
- 400: invalid search params, invalid address coordinate pair, invalid registration inputs, bad confirmation payload.
- 404: missing owned resources (order/address/checkout/refund/cart item) or domain entities.
- 409: dietary/allergen/budget/restaurant-closed/dish-unavailable cart conflicts, cart/checkout state conflicts, invalid order state transitions/cancellations, duplicate email/data integrity, optimistic locking.

## Recommended MCP Error Mapping

(Recommendation for MCP layer; backend behavior above is authoritative.)

- Preserve backend `message` and field `errors` when safe/useful.
- Map HTTP status to MCP/tool errors:
  - 400 -> `invalid_argument` / validation error; include field-level details.
  - 401 -> `unauthenticated`; trigger token refresh or re-login flow; do not retry blindly.
  - 403 -> `permission_denied` / policy denial; do not retry.
  - 404 -> `not_found`.
  - 409 -> `conflict` / business-rule violation; surface actionable message (e.g., cart changed, confirmation expired, order not cancellable).
  - 405/406/415 -> `invalid_request` (client bug/integration mismatch).
  - 500 -> `internal` / upstream failure; safe retry only for idempotent reads.
- Special cases:
  - Checkout confirm may be safely re-attempted only with same confirmation semantics; backend already returns existing checkout for used confirmation in some cases.
  - Cart/checkout/order mutations should not be auto-retried on 409 without re-reading state.
  - Never expose internal exception traces or secrets.
