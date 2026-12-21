
---
name: jpa-postgresql
description: Implements PostgreSQL database design, Spring Data JPA entities, relationships, repositories, Flyway migrations, indexing and query optimization.
---

# JPA and PostgreSQL Engineering Standards

## 1. Purpose

Design a reliable relational database for Twiggy Genie.

Always follow AGENTS.md and springboot-conventions.

## 2. Database Technology

- PostgreSQL.
- Spring Data JPA.
- Hibernate.
- Flyway.
- Java 21.

Never use Hibernate automatic schema updates in production.

Use:

spring.jpa.hibernate.ddl-auto=validate

Use Flyway for schema creation and modifications.

## 3. Entity Design

Entities must:

- Represent persistent domain objects.
- Use appropriate primary keys.
- Have appropriate column constraints.
- Use suitable Java types.
- Avoid unnecessary relationships.
- Protect invariants through domain methods.

Use:

@Entity
@Table(name = "restaurants")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)

Avoid Lombok @Data on entities.

Avoid public setters for every field.

## 4. Entity Relationships

Use relationships only when necessary:

- @ManyToOne
- @OneToMany
- @OneToOne
- @ManyToMany

Prefer unidirectional relationships unless bidirectional navigation is genuinely needed.

Use LAZY fetching by default for associations where appropriate.

Avoid unnecessary EAGER relationships.

Use mappedBy correctly.

Prevent circular serialization by returning DTOs instead of entities.

Be careful with cascade operations and orphan removal.

Never use CascadeType.ALL blindly.

## 5. Important Domain Entities

Evaluate the need for:

- User
- UserProfile
- Address
- Restaurant
- RestaurantHours
- Dish
- Cart
- CartItem
- Order
- OrderItem
- OrderConfirmation
- DeliveryStatusHistory

Design relationships based on the actual assignment requirements.

Do not create duplicate entities for the same concept.

## 6. Monetary Values

Never use float or double for money.

Use BigDecimal.

Use appropriate PostgreSQL NUMERIC precision and scale.

Perform explicit monetary rounding where required.

## 7. Dates and Times

Use appropriate Java date/time types.

Recommended:
- Instant for timestamps representing absolute time.
- LocalDate for dates.
- LocalTime for restaurant opening hours.
- OffsetDateTime where preserving an offset is required.

Store and process timestamps consistently, preferably in UTC.

Consider restaurant time zones when evaluating opening hours.

## 8. Repositories

Use Spring Data JPA repositories.

Example:

public interface RestaurantRepository
        extends JpaRepository<Restaurant, Long> {

    Optional<Restaurant> findByIdAndActiveTrue(Long id);
}

Rules:

- Keep repositories focused on data access.
- Avoid unnecessary custom queries.
- Use @Query when derived queries become unclear or insufficient.
- Use projections when only a subset of fields is needed.
- Use pagination for large search results.
- Avoid loading entire relationships unnecessarily.

## 9. Database Indexing

Add indexes based on actual query patterns.

Consider indexes for:

- Restaurant city.
- Restaurant active status.
- Restaurant cuisine.
- Dish restaurant ID.
- Dish availability.
- Dish dietary category.
- User email.
- Order user ID.
- Order status.
- Confirmation token lookup.

Avoid indexing every column.

Consider composite indexes when queries frequently filter by multiple columns.

Verify indexes using actual query patterns.

## 10. Database Constraints

Enforce important integrity rules in PostgreSQL.

Examples:

- NOT NULL.
- UNIQUE.
- FOREIGN KEY.
- CHECK.
- Appropriate indexes.

Application validation is not a replacement for database constraints.

Prevent duplicate user registrations using unique constraints.

Prevent invalid quantities and monetary values.

## 11. Flyway Migrations

Store migrations under:

src/main/resources/db/migration/

Naming:

V1__create_users.sql
V2__create_restaurants.sql
V3__create_dishes.sql
V4__create_carts_and_orders.sql

Rules:

- Never edit an already-applied migration in shared environments.
- Create a new migration for schema changes.
- Keep migrations small and understandable.
- Test migrations against a real PostgreSQL instance.
- Verify fresh database initialization.
- Avoid production data loss.

## 12. Query Performance

Watch for:

- N+1 query problems.
- Unnecessary entity loading.
- Unbounded queries.
- Excessive joins.
- Missing indexes.

Use:
- Pagination.
- DTO projections.
- Fetch joins where appropriate.
- Entity graphs when justified.
- Batch fetching when useful.

Do not introduce caching before measuring a real need.

## 13. Transactions

Use @Transactional at service boundaries.

Use readOnly = true for appropriate read operations.

Keep transaction boundaries short.

Avoid network calls while holding database transactions open.

Use appropriate transaction isolation and locking for concurrent cart and order operations.

## 14. Concurrency and Ordering

Order placement must handle concurrent requests safely.

Consider:
- Optimistic locking with @Version.
- Unique constraints.
- Idempotency keys.
- Atomic confirmation consumption.
- Transactional cart validation.

Do not assume two simultaneous requests cannot occur.

## 15. Dataset Import

The provided dataset contains approximately:

- 120 restaurants.
- 3,000 dishes.

Requirements:

- Inspect source files before implementation.
- Validate source fields.
- Preserve source identifiers.
- Handle duplicate records.
- Maintain restaurant-dish relationships.
- Make imports repeatable.
- Produce useful import reports.
- Avoid one database insert per row when batch processing is suitable.

Never silently discard invalid records.

## 16. Completion Checklist

- [ ] Correct entities.
- [ ] Correct relationships.
- [ ] No unnecessary EAGER fetching.
- [ ] Appropriate constraints.
- [ ] Appropriate indexes.
- [ ] Flyway migrations.
- [ ] No production ddl-auto update.
- [ ] No N+1 problems in important queries.
- [ ] Monetary values use BigDecimal.
- [ ] Transactions applied appropriately.
- [ ] Concurrency considered.
- [ ] Dataset import verified.
- [ ] PostgreSQL integration tests pass.
