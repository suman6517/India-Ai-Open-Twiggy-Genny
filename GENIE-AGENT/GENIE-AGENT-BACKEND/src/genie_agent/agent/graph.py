"""LangGraph graph definition."""

from __future__ import annotations

from typing import Any

from langchain_core.runnables import RunnableConfig
from langgraph.graph import END, START, StateGraph
from langgraph.graph.state import CompiledStateGraph

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.nodes import clarify, execute_tools, respond, understand, validate
from genie_agent.agent.routing import route_after_understand, route_after_validate
from genie_agent.agent.state import AgentState
from genie_agent.mcp.client import MCPClient


def build_graph(
    *,
    llm_service: LLMService,
    mcp_client: MCPClient | None = None,
    checkpointer: Any = None,
    max_tool_iterations: int = 4,
) -> CompiledStateGraph[Any]:
    """Build and compile the conversation graph."""
    graph: StateGraph[AgentState] = StateGraph(AgentState)

    async def understand_node(state: AgentState) -> dict[str, Any]:
        return await understand.run(state, llm_service=llm_service)

    async def clarify_node(state: AgentState) -> dict[str, Any]:
        return await clarify.run(state, llm_service=llm_service)

    async def execute_tools_node(state: AgentState, config: RunnableConfig) -> dict[str, Any]:
        if mcp_client is None:
            # No MCP client configured (e.g. local reasoning-only graph/tests).
            return {"selected_tool_calls": []}
        return await execute_tools.run(
            state,
            mcp_client=mcp_client,
            config=config,
            max_iterations=max_tool_iterations,
        )

    async def validate_node(state: AgentState) -> dict[str, Any]:
        return await validate.run(state, llm_service=llm_service)

    async def respond_node(state: AgentState) -> dict[str, Any]:
        return await respond.run(state, llm_service=llm_service)

    graph.add_node("understand", understand_node)
    graph.add_node("clarify", clarify_node)
    graph.add_node("execute_tools", execute_tools_node)
    graph.add_node("validate", validate_node)
    graph.add_node("respond", respond_node)

    graph.add_edge(START, "understand")
    graph.add_conditional_edges(
        "understand",
        route_after_understand,
        {"clarify": "clarify", "execute_tools": "execute_tools", "validate": "validate"},
    )
    graph.add_edge("clarify", "validate")
    graph.add_edge("execute_tools", "validate")
    graph.add_conditional_edges(
        "validate",
        route_after_validate,
        {"execute_tools": "execute_tools", "respond": "respond"},
    )
    graph.add_edge("respond", END)

    return graph.compile(checkpointer=checkpointer)
