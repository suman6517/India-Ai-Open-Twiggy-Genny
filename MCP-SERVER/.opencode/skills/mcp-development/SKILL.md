---
name: mcp-development
description: Project-specific FastMCP server architecture, tool design, Streamable HTTP transport and MCP protocol implementation.
---

# MCP Development Skill

## Project context
Build the Twiggy Genie MCP server in Python 3.12 using FastMCP 4.2.11.

## Architecture
Use the existing package boundaries:

- config: environment and application settings.
- server: FastMCP initialization and transport.
- tools: MCP tool definitions.
- clients: Spring Boot HTTP clients.
- schemas: Pydantic request and response models.
- services: application orchestration.
- utils: shared utilities.

Keep transport, business orchestration and HTTP communication separate.

## Tool design
- One tool should perform one clearly defined customer task.
- Use descriptive tool names and detailed descriptions.
- Use typed Pydantic input models where appropriate.
- Validate input before invoking backend services.
- Return structured, useful results.
- Keep error responses safe and actionable.
- Do not return unnecessary internal implementation details.

## Transport
- Use Streamable HTTP for remote interoperability.
- Verify exact FastMCP 4.2.11 APIs.
- Keep transport configuration separate from tool registration.
- Support graceful startup and shutdown.

## Business boundaries
- Spring Boot owns business rules, persistence, pricing, eligibility and authorization.
- MCP orchestrates verified backend operations.
- Never duplicate backend calculations.
- Never connect directly to PostgreSQL.

## Tool contract verification
Before creating a tool:
1. Identify its competition requirement.
2. Identify the corresponding backend endpoint.
3. Verify HTTP method, path and request schema.
4. Verify response schema and errors.
5. Define authentication requirements.
6. Identify mutation and confirmation risks.

Report missing contracts rather than inventing them.

## Completion checklist
- Correct tool contract.
- Typed inputs and outputs.
- Proper dependency injection.
- Async I/O.
- Appropriate error handling.
- Unit and protocol tests.
- No unauthorized business logic.
