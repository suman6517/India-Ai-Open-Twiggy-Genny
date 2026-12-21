
---
name: springboot-conventions
description: Enforces clean, consistent and professional Spring Boot Java coding standards, including Lombok, constructor injection, Java records, layered architecture and maintainable code.
---

# Spring Boot Coding Conventions

## 1. Purpose

Follow these conventions whenever creating, modifying or reviewing Java code in Twiggy Genie.

The objective is to produce:
- Clean and readable Java code.
- Consistent Spring Boot architecture.
- Minimal boilerplate.
- Proper dependency injection.
- Maintainable and testable classes.
- Production-quality implementations.

Always follow the root AGENTS.md.

## 2. Java Version

- Use Java 21.
- Prefer modern Java features where appropriate.
- Use Java records for immutable DTOs.
- Use switch expressions where they improve readability.
- Avoid unnecessarily complicated Java constructs.

## 3. Lombok Standards

Lombok is the preferred library for reducing boilerplate.

Use the following annotations appropriately:

| Annotation | Usage |
|---|---|
| @RequiredArgsConstructor | Constructor for required final fields |
| @Getter | Generate getters |
| @Setter | Generate setters only when needed |
| @Builder | Convenient object construction |
| @Slf4j | Logging |
| @NoArgsConstructor | Required framework constructors |
| @EqualsAndHashCode | Carefully controlled equality |

### Mandatory rules

1. Prefer @RequiredArgsConstructor for Spring components.
2. Never manually write ordinary getters and setters when Lombok can generate them.
3. Do not use @Data on JPA entities.
4. Avoid unnecessary setters on entities.
5. Do not use @Builder everywhere automatically.
6. Avoid @AllArgsConstructor for Spring services and controllers.
7. Do not combine Lombok annotations unnecessarily.
8. Ensure JPA entities have an appropriate no-argument constructor.

### Entity example

Use:

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Restaurant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private String description;

    public Restaurant(String name, String description) {
        this.name = name;
        this.description = description;
    }

    public void updateDescription(String description) {
        this.description = description;
    }
}

Avoid:

@Entity
@Data
public class Restaurant {
    // Avoid @Data on JPA entities.
}

## 4. Dependency Injection

Constructor injection is mandatory.

Preferred approach:

@Service
@RequiredArgsConstructor
public class RestaurantService {

    private final RestaurantRepository restaurantRepository;

    public Restaurant findById(Long id) {
        return restaurantRepository.findById(id)
            .orElseThrow(() ->
                new ResourceNotFoundException("Restaurant not found")
            );
    }
}

Rules:

- Use private final fields.
- Use @RequiredArgsConstructor.
- Never use field injection.
- Never use @Autowired on instance fields.
- Avoid setter injection.
- Avoid manually writing constructors that Lombok can generate.
- Use explicit constructors only when custom initialization is necessary.

## 5. Java Records and DTOs

Prefer records for request and response DTOs.

Example:

public record LoginRequest(
    @NotBlank String username,
    @NotBlank String password
) {}

public record LoginResponse(
    String accessToken,
    UserDto user
) {}

Rules:

- DTOs must not be JPA entities.
- Separate request and response DTOs.
- Use Bean Validation.
- Never expose password hashes or internal security fields.
- Avoid creating unnecessary DTO classes.
- Use regular classes when mutability or framework requirements justify them.

## 6. Naming Conventions

Follow standard Java naming conventions.

| Element | Convention | Example |
|---|---|---|
| Package | lowercase | controller |
| Class | PascalCase | RestaurantService |
| Method | camelCase | findRestaurant |
| Variable | camelCase | restaurantId |
| Constant | UPPER_SNAKE_CASE | MAX_ORDER_AMOUNT |
| Enum | PascalCase | OrderStatus |

Additional rules:

- Use meaningful names.
- Avoid abbreviations.
- Avoid spelling mistakes.
- Use singular names for entity classes.
- Use clear method names that explain their purpose.

## 7. Layered Architecture

Follow these responsibilities:

### Controller
- Handle HTTP requests.
- Validate request DTOs.
- Call services.
- Return HTTP responses.
- No business logic.
- No direct repository calls.

### Service
- Implement business rules.
- Coordinate repositories.
- Handle transaction boundaries.
- Perform domain validations.
- Keep methods focused.

### Repository
- Handle database access.
- Use Spring Data JPA.
- Avoid business logic.

### Mapper
- Convert entities to DTOs and DTOs to entities.
- Avoid exposing entities through API responses.

## 8. Service Implementation

- Use @Service.
- Use @RequiredArgsConstructor.
- Keep business logic in services.
- Use @Transactional where necessary.
- Use @Transactional(readOnly = true) for suitable read operations.
- Do not create transactions unnecessarily.
- Prefer specific domain exceptions over RuntimeException.
- Avoid very large service classes.

## 9. Logging

Use Lombok @Slf4j.

Example:

@Slf4j
@Service
@RequiredArgsConstructor
public class RestaurantService {

    public void processRestaurant() {
        log.info("Processing restaurant");
    }
}

Rules:

- Never use System.out.println.
- Never log passwords, JWTs or sensitive user data.
- Use appropriate logging levels.
- Do not log the same exception repeatedly without reason.

## 10. Exception Handling

- Use meaningful custom exceptions.
- Use @RestControllerAdvice for global exception handling.
- Return consistent error responses.
- Never expose stack traces to API consumers.
- Avoid generic RuntimeException for expected business errors.

## 11. Code Quality

Every class should:

- Have one clear responsibility.
- Use appropriate access modifiers.
- Avoid unnecessary public methods.
- Avoid duplicated logic.
- Avoid deeply nested conditions.
- Avoid unnecessary abstractions.
- Prefer readable code over clever code.
- Use immutable fields wherever practical.

Do not introduce design patterns simply for the sake of using them.

## 12. Before Creating Any Class

The developer must:

1. Check existing package structure.
2. Check whether a similar class already exists.
3. Follow existing naming conventions.
4. Identify the correct layer.
5. Select appropriate Lombok annotations.
6. Use constructor injection.
7. Add validation and exception handling where required.
8. Add tests when appropriate.

## 13. Final Review Checklist

Before marking Java code complete, verify:

- [ ] Lombok used appropriately.
- [ ] Constructor injection used.
- [ ] No unnecessary getters or setters.
- [ ] No @Data on JPA entities.
- [ ] DTOs separated from entities.
- [ ] Correct package and naming conventions.
- [ ] No business logic in controllers.
- [ ] No database access in controllers.
- [ ] Transactions applied appropriately.
- [ ] No duplicated code.
- [ ] No sensitive information in logs.
- [ ] Code is readable and maintainable.

If existing code violates these standards, do not refactor unrelated classes automatically. Explain the issue and make targeted improvements.