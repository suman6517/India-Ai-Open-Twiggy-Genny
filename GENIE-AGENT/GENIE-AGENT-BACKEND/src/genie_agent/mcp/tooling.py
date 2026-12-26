"""Helpers for converting MCP tools to agent/LLM tool definitions."""

from __future__ import annotations

from typing import Any

from genie_agent.mcp.tool_registry import MCPToolMetadata


def to_langchain_tool_specs(tools: list[MCPToolMetadata]) -> list[dict[str, Any]]:
    """Convert discovered MCP tools to LangChain-compatible tool specs."""
    specs: list[dict[str, Any]] = []
    for tool in tools:
        specs.append(
            {
                "type": "function",
                "function": {
                    "name": tool.name,
                    "description": tool.description,
                    "parameters": tool.input_schema or {"type": "object", "properties": {}},
                },
            }
        )
    return specs


def validate_required_args(tool: MCPToolMetadata, arguments: dict[str, Any]) -> list[str]:
    """Return missing required argument names."""
    required = tool.input_schema.get("required")
    if not isinstance(required, list):
        return []
    return [str(name) for name in required if name not in arguments]
