
---
name: dataset-import
description: Inspects, validates and imports Twiggy Genie restaurant and dish JSON/CSV datasets into PostgreSQL using safe repeatable import procedures.
---

# Dataset Import Standards

## 1. Purpose

Import the assignment-provided restaurant and dish dataset into PostgreSQL.

Expected dataset:
- Approximately 120 restaurants.
- Approximately 3,000 dishes.
- JSON and CSV files.

Never assume the exact field names or file structure before inspecting the supplied files.

## 2. Initial Inspection

Before implementation:

1. Locate all dataset files.
2. Identify JSON and CSV formats.
3. Inspect sample records.
4. Identify unique source IDs.
5. Identify restaurant-dish relationships.
6. Identify required and optional fields.
7. Identify missing or malformed records.
8. Document the field mapping.

Never invent missing dataset values.

## 3. Data Mapping

Create explicit mapping between source fields and application entities.

Check:

- Restaurant identifiers.
- Restaurant names.
- Locations.
- Cuisines.
- Ratings.
- Opening hours.
- Delivery information.
- Dish identifiers.
- Dish names.
- Descriptions.
- Prices.
- Dietary categories.
- Ingredients.
- Allergens.
- Availability.

Preserve original source identifiers where appropriate.

## 4. Validation

Validate:

- Required fields.
- Correct data types.
- Numeric ranges.
- Valid monetary values.
- Valid restaurant references.
- Unique identifiers.
- Valid dietary categories.
- Valid ingredient and allergen information.

Do not silently discard invalid records.

Report invalid records and reasons.

## 5. Import Architecture

Keep import logic separate from normal HTTP controllers.

Use a dedicated importer or command-line runner.

Use appropriate transaction boundaries and batch inserts.

Avoid making one database insert per record when efficient batch processing is possible.

Avoid loading extremely large files into memory unnecessarily.

## 6. Idempotency

Imports must be repeatable.

Rules:

- Avoid duplicate restaurants.
- Avoid duplicate dishes.
- Use source IDs or stable unique keys.
- Handle existing records explicitly.
- Never overwrite user-created data unexpectedly.
- Document update versus insert behavior.

## 7. Relationships

Ensure:

- Every dish references a valid restaurant.
- Restaurant deletion does not accidentally destroy unrelated data.
- Foreign keys are valid.
- Dataset identifiers are preserved consistently.

## 8. Import Reporting

Produce an import summary containing:

- Total source restaurants.
- Restaurants inserted.
- Restaurants updated.
- Invalid restaurants.
- Total source dishes.
- Dishes inserted.
- Dishes updated.
- Invalid dishes.
- Skipped duplicates.
- Import errors.

The report must reflect actual database operations.

## 9. Performance

Consider:

- Hibernate JDBC batching.
- JDBC batch operations.
- Appropriate transaction sizes.
- Index creation timing.
- Query efficiency.

Measure performance before adding complexity.

## 10. Testing

Test:

- Fresh database import.
- Repeated import.
- Duplicate records.
- Missing restaurant references.
- Malformed CSV.
- Invalid JSON.
- Missing required fields.
- Incorrect prices.
- Partial import failures.
- Database constraints.

## 11. Completion Checklist

- [ ] Source files inspected.
- [ ] Field mapping documented.
- [ ] Validation implemented.
- [ ] Restaurant import works.
- [ ] Dish import works.
- [ ] Relationships verified.
- [ ] Duplicate handling works.
- [ ] Repeated imports are safe.
- [ ] Import report generated.
- [ ] Database counts verified.
- [ ] Import tests pass.