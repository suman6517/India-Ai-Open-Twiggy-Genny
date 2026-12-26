"""MCP tool metadata registry."""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any


@dataclass(slots=True)
class MCPToolMetadata:
    """Discovered MCP tool metadata."""

    name: str
    description: str
    input_schema: dict[str, Any] = field(default_factory=dict)
    output_schema: dict[str, Any] | None = None


class MCPToolRegistry:
    """In-memory registry of discovered MCP tools."""

    def __init__(self) -> None:
        self._tools: dict[str, MCPToolMetadata] = {}

    def register_many(self, tools: list[MCPToolMetadata]) -> None:
        """Replace registry contents with discovered tools."""
        self._tools = {tool.name: tool for tool in tools}

    def get(self, name: str) -> MCPToolMetadata | None:
        """Get tool metadata by name."""
        return self._tools.get(name)

    def all_tools(self) -> list[MCPToolMetadata]:
        """List all known tools."""
        return list(self._tools.values())

    def names(self) -> list[str]:
        """List tool names."""
        return list(self._tools.keys())
