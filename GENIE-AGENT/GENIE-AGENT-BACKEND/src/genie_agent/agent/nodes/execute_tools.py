"""Execute MCP tools node."""

from __future__ import annotations

from typing import Any

from langchain_core.runnables import RunnableConfig

from genie_agent.agent.state import AgentState
from genie_agent.agent.tool_policy import is_mutation_tool, is_tool_allowed
from genie_agent.mcp.client import MCPClient
from genie_agent.mcp.errors import MCPClientError


def _get_auth_token(config: RunnableConfig | None) -> str | None:
    configurable = (config or {}).get("configurable") or {}
    token = configurable.get("auth_token")
    if isinstance(token, str) and token.strip():
        return token.strip()
    return None


async def run(
    state: AgentState,
    *,
    mcp_client: MCPClient,
    config: RunnableConfig | None = None,
    max_iterations: int = 4,
) -> dict[str, Any]:
    """Execute selected tool calls via MCP client."""
    selected = list(state.get("selected_tool_calls") or [])
    if not selected:
        return {"selected_tool_calls": []}

    iterations = int(state.get("tool_iterations") or 0)
    if iterations >= max_iterations:
        return {
            "selected_tool_calls": [],
            "error": "tool_iteration_limit",
            "safety_blocks": [*(state.get("safety_blocks") or []), "Tool iteration limit reached."],
        }

    auth_token = _get_auth_token(config)
    if not auth_token:
        return {
            "selected_tool_calls": [],
            "error": "missing_auth_token",
            "response": "Authentication is required to perform this action.",
        }

    # Ensure tool discovery/registry is populated.
    if not mcp_client.registry.names():
        try:
            await mcp_client.list_tools(auth_token=auth_token)
        except MCPClientError as exc:
            return {
                "selected_tool_calls": [],
                "error": exc.code,
                "response": f"I couldn't access tools right now: {exc.message}",
            }

    known_tools = set(mcp_client.registry.names())
    results = list(state.get("tool_results") or [])
    safety_blocks = list(state.get("safety_blocks") or [])

    for call in selected:
        name = str(call.get("name") or "").strip()
        args = call.get("arguments") or {}
        if not isinstance(args, dict):
            args = {}
        if not name:
            safety_blocks.append("Skipped invalid empty tool name.")
            continue
        if name not in known_tools:
            safety_blocks.append(f"Tool '{name}' is not available.")
            continue
        if not is_tool_allowed(name):
            safety_blocks.append(f"Tool '{name}' is blocked by application policy.")
            results.append({"name": name, "blocked": True, "reason": "policy_blocked"})
            continue

        # Deterministic arg validation against discovered schema (basic required check).
        meta = mcp_client.registry.get(name)
        required = []
        if meta and isinstance(meta.input_schema, dict):
            req = meta.input_schema.get("required")
            if isinstance(req, list):
                required = [str(x) for x in req]
        missing = [k for k in required if k not in args]
        if missing:
            return {
                "selected_tool_calls": [],
                "pending_clarification": f"I need {', '.join(missing)} before I can continue.",
                "safety_blocks": safety_blocks,
                "tool_results": results,
            }

        try:
            result = await mcp_client.call_tool(name=name, arguments=args, auth_token=auth_token)
            results.append(
                {
                    "name": name,
                    "arguments": args,
                    "is_error": result.is_error,
                    "structured_content": result.structured_content,
                    "content": result.content,
                    "mutation": is_mutation_tool(name),
                }
            )
        except MCPClientError as exc:
            results.append(
                {
                    "name": name,
                    "arguments": args,
                    "is_error": True,
                    "error": exc.message,
                    "code": exc.code,
                    "mutation": is_mutation_tool(name),
                }
            )
            # No mutation auto-retry; stop on errors.
            break

    return {
        "tool_results": results,
        "selected_tool_calls": [],
        "tool_iterations": iterations + 1,
        "safety_blocks": safety_blocks,
    }
