
---
name: rest-api-design
description: Designs consistent production-quality REST APIs using Spring Boot, including controllers, DTOs, validation, HTTP semantics, pagination and exception handling.
---

# REST API Design Standards

## 1. Purpose

Design REST APIs for Twiggy Genie following consistent HTTP conventions and clean Spring Boot architecture.

Always follow the root AGENTS.md and springboot-conventions skill.

## 2. API Versioning

Use /api/v1 as the standard API prefix.

Important exception:
POST /api/eval/token

This evaluation endpoint must remain exactly as specified in the assignment.

Do not accidentally prefix it with /api/v1.

## 3. REST Conventions

Use HTTP methods correctly:

- GET: Retrieve resources.
- POST: Create resources or execute resource actions.
- PUT: Replace a resource.
- PATCH: Partially update a resource.
- DELETE: Delete a resource.

Use resource-oriented endpoint names.

Preferred:
GET /api/v1/restaurants
GET /api/v1/restaurants/{id}
GET /api/v1/restaurants/{id}/menu
POST /api/v1/cart/items
GET /api/v1/cart
POST /api/v1/orders
GET /api/v1/orders/{id}

Avoid:
GET /api/v1/getRestaurants
POST /api/v1/createOrder

## 4. Controller Standards

- Use @RestController.
- Use @RequestMapping.
- Use constructor injection through @RequiredArgsConstructor.
- Use @Valid for request validation.
- Use ResponseEntity when explicit HTTP response control is useful.
- Keep controllers thin.
- Never inject repositories directly into controllers.
- Never implement business logic inside controllers.

Example:

@RestController
@RequestMapping("/api/v1/restaurants")
@RequiredArgsConstructor
public class RestaurantController {

    private final RestaurantService restaurantService;

    @GetMapping
    public ResponseEntity<List<RestaurantDto>> getRestaurants() {
        return ResponseEntity.ok(
            restaurantService.getRestaurants()
        );
    }
}

## 5. DTO Standards

- Use Java records for suitable request and response DTOs.
- Separate request DTOs from response DTOs.
- Use Jakarta Bean Validation.
- Never expose JPA entities directly.
- Never expose passwords, tokens or internal security data.
- Do not accept server-managed fields from clients.

Example:

public record CreateRestaurantRequest(
    @NotBlank String name,
    @NotBlank String city
) {}

## 6. HTTP Status Codes

Use appropriate status codes:

- 200 OK: Successful retrieval or update.
- 201 CREATED: Successful resource creation.
- 204 NO_CONTENT: Successful deletion without response body.
- 400 BAD_REQUEST: Invalid request.
- 401 UNAUTHORIZED: Missing or invalid authentication.
- 403 FORBIDDEN: Authenticated user lacks permission.
- 404 NOT_FOUND: Resource not found.
- 409 CONFLICT: Duplicate or conflicting operation.
- 422 UNPROCESSABLE_ENTITY: Valid request structure but unacceptable business input, where appropriate.
- 500 INTERNAL_SERVER_ERROR: Unexpected server error.

Do not return 200 for every operation.

## 7. Validation

Use Jakarta Validation annotations where appropriate:

- @NotNull
- @NotBlank
- @NotEmpty
- @Email
- @Size
- @Min
- @Max
- @Positive
- @PositiveOrZero
- @DecimalMin

Use custom validators when standard annotations are insufficient.

Validate at both request and business-rule levels.

## 8. Error Response Structure

Use a consistent error response.

Example:

{
  "timestamp": "2026-12-21T10:00:00Z",
  "status": 400,
  "error": "BAD_REQUEST",
  "message": "Invalid request",
  "path": "/api/v1/cart/items"
}

Implement global handling using @RestControllerAdvice.

Never expose internal exception details or stack traces.

## 9. Pagination and Filtering

Use Spring Data Pageable for large datasets.

Support relevant filters such as:

- City
- Cuisine
- Price range
- Rating
- Dietary category
- Availability

Do not load all restaurants and dishes into memory for every search.

Use database queries for filtering.

## 10. Authentication

- Use Spring Security.
- Extract user identity from the authenticated security context.
- Never trust user IDs supplied in request bodies.
- Apply authorization to every user-owned resource.
- Keep public and protected endpoints explicit.

## 11. API Documentation

Use OpenAPI/Swagger where appropriate.

Document:
- Endpoint purpose.
- HTTP method.
- Request schema.
- Response schema.
- Authentication requirements.
- Error responses.

## 12. Completion Checklist

- [ ] Correct HTTP method.
- [ ] Consistent URL naming.
- [ ] Proper request and response DTOs.
- [ ] Validation implemented.
- [ ] Correct status codes.
- [ ] Global exception handling.
- [ ] Authentication and authorization.
- [ ] No repository calls in controllers.
- [ ] No business logic in controllers.
- [ ] API documentation updated.
- [ ] Tests added.