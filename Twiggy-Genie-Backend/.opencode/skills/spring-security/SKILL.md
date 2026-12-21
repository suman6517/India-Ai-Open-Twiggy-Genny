
---
name: spring-security
description: Implements secure Spring Security authentication, JWT validation, authorization, user isolation, evaluation tokens and service-to-service authentication.
---

# Spring Security Standards

## 1. Purpose

Implement secure authentication and authorization for Twiggy Genie.

Security must be enforced by the backend, not by frontend checks or AI prompts.

Always follow AGENTS.md.

## 2. Security Principles

- Deny access by default to protected resources.
- Apply least privilege.
- Validate identity on every protected request.
- Never trust user IDs from request bodies.
- Never expose credentials.
- Never log tokens or passwords.
- Never bypass security for convenience.

## 3. Authentication

Use Spring Security.

Implement stateless authentication where appropriate.

Use a suitable password encoder such as BCryptPasswordEncoder.

Never store plaintext passwords.

Registration must validate:
- Username uniqueness.
- Email uniqueness.
- Password requirements.
- Required profile information.

Never return password hashes in responses.

## 4. JWT

Use a maintained and compatible JWT library.

JWT requirements:

- Signed tokens.
- Explicit expiration.
- Appropriate issuer and audience validation.
- Validate signature.
- Validate expiration.
- Validate relevant claims.
- Reject malformed tokens.

Use secure secrets from environment variables or a secret manager.

Never hardcode signing secrets.

Avoid placing sensitive information in JWT claims.

## 5. Security Filter

Use an appropriate OncePerRequestFilter or equivalent Spring Security integration.

The filter must:

1. Read the Authorization header.
2. Extract the bearer token.
3. Validate the token.
4. Extract authenticated identity.
5. Load or establish the required principal.
6. Populate the SecurityContext.
7. Reject invalid authentication.

Do not authenticate requests using unverified JWT claims.

## 6. Authenticated User Context

All user-owned resources must use the authenticated principal.

Examples:

- Cart.
- Orders.
- User preferences.
- Addresses.
- Order confirmations.

Never accept a userId from an AI tool call as proof of identity.

Never allow a user to access another user's cart or orders.

## 7. Authorization

Use endpoint and method-level authorization where appropriate.

Consider:

- ROLE_USER.
- ROLE_ADMIN.

Use @PreAuthorize where justified.

Distinguish:
- 401 Unauthorized.
- 403 Forbidden.

Do not rely exclusively on frontend authorization.

## 8. Evaluation Token Endpoint

Implement the exact assignment contract:

POST /api/eval/token

Requirements:

- Accept the required evaluation profile.
- Create a fresh user as specified.
- Create the associated user profile.
- Return a usable bearer token.
- Ensure the token works with the MCP server.
- Avoid returning sensitive information.

Do not change the required endpoint path.

Protect the endpoint against misuse according to the assignment requirements.

Do not impose an undocumented authentication requirement that prevents the evaluator from using it.

## 9. MCP Service Authentication

The Python MCP server must authenticate users individually.

Recommended flow:

1. External MCP client sends a bearer token.
2. MCP server validates the token through a protected Spring Boot authentication mechanism.
3. MCP server establishes the authenticated user context.
4. MCP tool calls execute with that user context.
5. Spring Boot independently validates authorization for commerce operations.

Never trust arbitrary user IDs supplied by the LLM.

Use secure internal service credentials for service-to-service authentication.

Do not expose internal credentials to external MCP clients.

Do not forward arbitrary client-controlled headers.

## 10. CORS and CSRF

Configure CORS using explicit allowed origins.

Do not use unrestricted wildcard origins with credentials.

For stateless bearer-token APIs, configure CSRF according to the actual authentication and browser threat model.

Do not disable security protections without documenting the reason.

## 11. Evaluation and Testing

Test:

- Missing token.
- Invalid token.
- Expired token.
- Tampered token.
- Incorrect issuer.
- Incorrect audience.
- User A accessing User B's cart.
- User A accessing User B's order.
- Missing permissions.
- Invalid evaluation profiles.
- MCP token propagation.

## 12. Secret Management

Use environment variables or managed secret storage.

Examples:

JWT_SECRET
DATABASE_URL
DATABASE_USERNAME
DATABASE_PASSWORD
MCP_INTERNAL_CLIENT_SECRET

Never commit real values.

Keep local secrets in ignored environment files.

## 13. Security Review Checklist

- [ ] Passwords hashed.
- [ ] JWT signature validated.
- [ ] JWT expiry validated.
- [ ] User identity comes from trusted authentication.
- [ ] User-owned resources are isolated.
- [ ] Evaluation token contract works.
- [ ] MCP authentication works.
- [ ] Internal service calls are protected.
- [ ] CORS configured safely.
- [ ] Secrets are not committed.
- [ ] Sensitive data is not logged.
- [ ] Security tests pass.