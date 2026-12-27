"""Chat orchestration service."""

from __future__ import annotations

from typing import Any, cast
from uuid import UUID

from langchain_core.messages import HumanMessage
from langchain_core.runnables import RunnableConfig

from genie_agent.agent.graph import build_graph
from genie_agent.agent.llm import create_chat_model
from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.structured_blocks import map_tool_results_to_structured_blocks
from genie_agent.config.settings import Settings
from genie_agent.mcp.client import MCPClient
from genie_agent.services.auth_service import AuthService
from genie_agent.services.conversation_service import ConversationService


class ChatService:
    def __init__(
        self,
        *,
        settings: Settings,
        auth_service: AuthService,
        conversation_service: ConversationService,
        checkpointer: Any = None,
    ) -> None:
        self._settings = settings
        self._auth_service = auth_service
        self._conversations = conversation_service
        self._checkpointer = checkpointer

    async def handle_message(
        self,
        *,
        session_id: str,
        user_id: str,
        message: str,
        conversation_id: UUID | None = None,
        interaction_response: dict[str, Any] | None = None,
    ) -> dict[str, Any]:
        if conversation_id is None:
            conv = await self._conversations.create(
                user_id=user_id, auth_session_id=session_id, title=message[:60]
            )
            conversation_id = conv.conversation_id
        else:
            await self._conversations.get_owned(conversation_id=conversation_id, user_id=user_id)

        await self._conversations.append_message(
            conversation_id=conversation_id, user_id=user_id, role="user", content=message
        )

        access_token = await self._auth_service.get_access_token(session_id)
        if not access_token:
            raise PermissionError("Session expired or invalid")

        llm = LLMService(model=create_chat_model(self._settings))
        mcp_client = MCPClient(self._settings)
        graph = build_graph(llm_service=llm, mcp_client=mcp_client, checkpointer=self._checkpointer)

        state = {
            "messages": [HumanMessage(content=message)],
            "conversation_id": str(conversation_id),
            "user_id": user_id,
            "user_message": message,
            "interaction_response": interaction_response,
            # Current-turn scoped output fields (preserve slots/pending confirmations)
            "tool_results": [],
            "selected_tool_calls": [],
            "pending_clarification": None,
            "safety_blocks": [],
            "response": "",
            "error": None,
            "tool_iterations": 0,
        }
        config: RunnableConfig = {
            "configurable": {
                "thread_id": str(conversation_id),
                "auth_token": access_token,
            }
        }
        result = await graph.ainvoke(cast(Any, state), config=config)

        response = str(result.get("response") or "I couldn't complete that request.")
        structured_blocks = map_tool_results_to_structured_blocks(
            list(result.get("tool_results") or [])
        )
        interaction = result.get("pending_interaction")
        if isinstance(interaction, dict):
            interaction = {k: v for k, v in interaction.items() if k != "pending_action"}
        await self._conversations.append_message(
            conversation_id=conversation_id,
            user_id=user_id,
            role="assistant",
            content=response,
            structured_blocks=structured_blocks or None,
        )
        return {
            "conversation_id": conversation_id,
            "response": response,
            "status": "ok",
            "structured_blocks": structured_blocks,
            "interaction": interaction,
        }
