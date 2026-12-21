
---
name: testing
description: Creates maintainable Spring Boot unit, integration, repository, security and API tests using JUnit 5, Mockito, MockMvc and Testcontainers.
---

# Testing Engineering Standards

## 1. Purpose

Ensure Twiggy Genie backend features are correct, secure and reliable.

Follow AGENTS.md and the relevant development skills.

## 2. Testing Stack

Use:

- JUnit 5.
- Mockito.
- Spring Boot Test.
- MockMvc.
- Testcontainers.
- AssertJ where useful.

Use compatible versions managed by Spring Boot dependency management.

## 3. Unit Tests

Test business logic independently.

Use Mockito for external dependencies.

Prefer:

@ExtendWith(MockitoExtension.class)

Test:
- Successful scenarios.
- Invalid inputs.
- Missing resources.
- Business rule violations.
- Unexpected repository results.

Avoid unnecessarily mocking simple value objects.

## 4. Service Tests

Verify:

- Correct business logic.
- Repository interactions.
- Transaction-related behavior where relevant.
- Exception conditions.
- User ownership validation.

Test behavior rather than private implementation details.

## 5. Controller Tests

Use MockMvc or appropriate Spring Boot integration tests.

Verify:
- HTTP method.
- URL.
- Request validation.
- HTTP status.
- Response structure.
- Authentication.
- Authorization.
- Error handling.

Do not test only whether the controller returns 200.

## 6. Repository Tests

Use PostgreSQL through Testcontainers for database-specific behavior.

Verify:
- Entity persistence.
- Relationships.
- Unique constraints.
- Foreign keys.
- Custom queries.
- Pagination.
- Transaction behavior.

Do not rely only on H2 when PostgreSQL behavior is important.

## 7. Security Tests

Test:

- Unauthenticated requests.
- Invalid JWT.
- Expired JWT.
- Valid JWT.
- Incorrect roles.
- Cross-user access.
- User identity propagation.
- Evaluation-token endpoint.

Verify that one user cannot access another user's resources.

## 8. Commerce Tests

Test:

- Restaurant search.
- Menu filtering.
- Dish availability.
- Cart creation.
- Cart item addition.
- Cart quantity updates.
- Price calculations.
- Budget enforcement.
- Allergy restrictions.
- Dietary restrictions.
- Order preview.
- Order confirmation.
- Duplicate order attempts.
- Order cancellation.
- Delivery status transitions.

## 9. Confirmation Tests

The confirmation flow must be tested carefully.

Verify:
- Valid confirmation ID.
- Expired confirmation ID.
- Unknown confirmation ID.
- Wrong user's confirmation ID.
- Modified cart after preview.
- Reused confirmation ID.
- Concurrent order attempts.

A confirmation must never be accepted merely because the LLM says it is valid.

## 10. Test Data

- Use predictable test fixtures.
- Keep tests independent.
- Avoid relying on test execution order.
- Clean up data appropriately.
- Do not depend on production databases.

## 11. Test Naming

Use descriptive names.

Example:

shouldRejectOrderWhenDishContainsUserAllergen()

shouldPreventUserFromAccessingAnotherUsersCart()

shouldRejectExpiredOrderConfirmation()

## 12. Test Quality

- Avoid unnecessary test duplication.
- Test meaningful behavior.
- Avoid brittle implementation-specific assertions.
- Verify important edge cases.
- Keep tests deterministic.
- Do not disable failing tests just to obtain a green build.

## 13. Running Tests

Use the Maven wrapper when available.

Run:

./mvnw test

For full verification:

./mvnw verify

If integration tests require Docker, verify Docker is available.

## 14. Completion Checklist

- [ ] Unit tests added.
- [ ] Service tests added.
- [ ] Controller tests added.
- [ ] Repository integration tests added.
- [ ] Security tests added.
- [ ] Commerce edge cases tested.
- [ ] Confirmation flow tested.
- [ ] PostgreSQL behavior tested.
- [ ] Relevant tests pass.
- [ ] Actual test results reported.