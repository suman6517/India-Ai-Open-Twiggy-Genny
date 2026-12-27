"""Chat and conversation routes."""
# ruff: noqa: E501

from __future__ import annotations

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException, Request

from genie_agent.api import dependencies
from genie_agent.schemas.conversation import (
    ChatRequest,
    ChatResponse,
    ConversationDetail,
    ConversationMessage,
    ConversationSummary,
)
from genie_agent.services.auth_service import AuthSessionView
from genie_agent.services.chat_service import ChatService
from genie_agent.services.conversation_service import ConversationNotFoundError, ConversationService

router = APIRouter(tags=["chat"])
AuthSession = Annotated[AuthSessionView, Depends(dependencies.get_authenticated_session)]


def _conversation_service(request: Request) -> ConversationService:
    pool = getattr(request.app.state, "db_pool", None)
    if pool is None:
        raise HTTPException(status_code=503, detail="Database not initialized")
    settings = dependencies.get_app_settings(request)
    return ConversationService(pool=pool, schema=settings.db_schema)


def _chat_service(request: Request) -> ChatService:
    pool = getattr(request.app.state, "db_pool", None)
    if pool is None:
        raise HTTPException(status_code=503, detail="Database not initialized")
    settings = dependencies.get_app_settings(request)
    auth_service = dependencies.get_auth_service(request)
    conv_service = ConversationService(pool=pool, schema=settings.db_schema)
    checkpointer = getattr(request.app.state, "checkpointer", None)
    return ChatService(
        settings=settings,
        auth_service=auth_service,
        conversation_service=conv_service,
        checkpointer=checkpointer,
    )


@router.post("/chat", response_model=ChatResponse)
async def chat(request: Request, payload: ChatRequest, session: AuthSession) -> ChatResponse:
    if not session.user_id:
        raise HTTPException(status_code=401, detail="Authenticated user identity unavailable")
    service = _chat_service(request)
    try:
        result = await service.handle_message(
            session_id=session.session_id,
            user_id=session.user_id,
            message=payload.message,
            conversation_id=payload.conversation_id,
            interaction_response=(
                payload.interaction_response.model_dump() if payload.interaction_response else None
            ),
        )
    except ConversationNotFoundError as exc:
        raise HTTPException(status_code=404, detail="Conversation not found") from exc
    except PermissionError as exc:
        raise HTTPException(status_code=401, detail=str(exc)) from exc
    return ChatResponse.model_validate(result)


@router.get("/conversations", response_model=list[ConversationSummary])
async def list_conversations(request: Request, session: AuthSession) -> list[ConversationSummary]:
    if not session.user_id:
        raise HTTPException(status_code=401, detail="Authenticated user identity unavailable")
    svc = _conversation_service(request)
    rows = await svc.list_owned(user_id=session.user_id)
    return [
        ConversationSummary(
            conversation_id=r.conversation_id,
            title=r.title,
            status=r.status,
            created_at=r.created_at,
            updated_at=r.updated_at,
            last_message_preview=r.last_message_preview,
        )
        for r in rows
    ]


@router.get("/conversations/{conversation_id}", response_model=ConversationDetail)
async def get_conversation(
    conversation_id: UUID, request: Request, session: AuthSession
) -> ConversationDetail:
    if not session.user_id:
        raise HTTPException(status_code=401, detail="Authenticated user identity unavailable")
    svc = _conversation_service(request)
    try:
        conv = await svc.get_owned(conversation_id=conversation_id, user_id=session.user_id)
        msgs = await svc.list_messages(conversation_id=conversation_id, user_id=session.user_id)
    except ConversationNotFoundError as exc:
        raise HTTPException(status_code=404, detail="Conversation not found") from exc
    return ConversationDetail(
        conversation=ConversationSummary(
            conversation_id=conv.conversation_id,
            title=conv.title,
            status=conv.status,
            created_at=conv.created_at,
            updated_at=conv.updated_at,
            last_message_preview=conv.last_message_preview,
        ),
        messages=[
            ConversationMessage.model_validate(
                {
                    "role": m.role,
                    "content": m.content,
                    "created_at": m.created_at,
                    "structured_blocks": m.structured_blocks,
                }
            )
            for m in msgs
        ],
    )


@router.delete("/conversations/{conversation_id}")
async def delete_conversation(
    conversation_id: UUID, request: Request, session: AuthSession
) -> dict[str, object]:
    if not session.user_id:
        raise HTTPException(status_code=401, detail="Authenticated user identity unavailable")
    svc = _conversation_service(request)
    try:
        await svc.get_owned(conversation_id=conversation_id, user_id=session.user_id)
    except ConversationNotFoundError as exc:
        raise HTTPException(status_code=404, detail="Conversation not found") from exc

    # Delete checkpoint after ownership verification.
    checkpointer = getattr(request.app.state, "checkpointer", None)
    if checkpointer is not None and hasattr(checkpointer, "adelete_thread"):
        await checkpointer.adelete_thread(str(conversation_id))

    try:
        await svc.delete_owned(conversation_id=conversation_id, user_id=session.user_id)
    except ConversationNotFoundError as exc:
        raise HTTPException(status_code=404, detail="Conversation not found") from exc
    return {"success": True, "conversation_id": str(conversation_id)}
