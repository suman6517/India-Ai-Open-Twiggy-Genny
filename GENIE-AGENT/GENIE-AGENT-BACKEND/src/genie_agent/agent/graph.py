"""LangGraph graph definition."""

from __future__ import annotations

from typing import Any

from langgraph.graph import END, START, StateGraph
from langgraph.graph.state import CompiledStateGraph

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.nodes import clarify, respond, understand, validate
from genie_agent.agent.routing import route_after_understand, route_after_validate
from genie_agent.agent.state import AgentState


def build_graph(
    *,
    llm_service: LLMService,
    checkpointer: Any = None,
) -> CompiledStateGraph[Any]:
    """Build and compile the conversation graph."""
    graph: StateGraph[AgentState] = StateGraph(AgentState)

    async def understand_node(state: AgentState) -> dict[str, Any]:
        return await understand.run(state, llm_service=llm_service)

    async def clarify_node(state: AgentState) -> dict[str, Any]:
        return await clarify.run(state, llm_service=llm_service)

    async def validate_node(state: AgentState) -> dict[str, Any]:
        return await validate.run(state, llm_service=llm_service)

    async def respond_node(state: AgentState) -> dict[str, Any]:
        return await respond.run(state, llm_service=llm_service)

    graph.add_node("understand", understand_node)
    graph.add_node("clarify", clarify_node)
    graph.add_node("validate", validate_node)
    graph.add_node("respond", respond_node)

    graph.add_edge(START, "understand")
    graph.add_conditional_edges(
        "understand",
        route_after_understand,
        {
            "clarify": "clarify",
            "validate": "validate",
        },
    )
    graph.add_edge("clarify", "validate")
    graph.add_conditional_edges("validate", route_after_validate, {"respond": "respond"})
    graph.add_edge("respond", END)

    return graph.compile(checkpointer=checkpointer)
