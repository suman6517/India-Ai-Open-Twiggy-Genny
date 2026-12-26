"""Phase C structured_blocks API compatibility tests."""

from __future__ import annotations

from uuid import uuid4

from fastapi.testclient import TestClient

from genie_agent.api import dependencies
from genie_agent.main import create_app
from genie_agent.schemas.conversation import ChatResponse, ConversationMessage


def test_chat_response_schema_backward_compatible() -> None:
    r = ChatResponse(conversation_id="c1", response="ok", status="ok")
    assert r.structured_blocks == []
    dumped = r.model_dump()
    assert dumped["response"] == "ok"
    assert dumped["conversation_id"] == "c1"


def test_conversation_message_allows_structured_blocks() -> None:
    m = ConversationMessage(
        role="assistant",
        content="hi",
        structured_blocks=[{"type": "restaurants", "restaurants": [{"id": "R1", "name": "A"}]}],
    )
    assert m.structured_blocks is not None
    assert m.structured_blocks[0].type == "restaurants"


def test_chat_route_returns_structured_blocks(monkeypatch) -> None:
    class FakeAuth:
        async def get_session(self, session_id):
            from genie_agent.services.auth_service import AuthSessionView

            return AuthSessionView(
                session_id=session_id, user_id="u1", session_type="customer", access_expires_at=None
            )

    monkeypatch.setattr(dependencies, "get_auth_service", lambda request=None: FakeAuth())
    app = create_app()

    async def fake_handle_message(self, **kwargs):
        return {
            "conversation_id": uuid4(),
            "response": "Here are restaurants.",
            "status": "ok",
            "structured_blocks": [
                {"type": "restaurants", "restaurants": [{"id": "R1", "name": "A"}]}
            ],
        }

    monkeypatch.setattr(
        "genie_agent.api.routes.chat._chat_service",
        lambda request: type("S", (), {"handle_message": fake_handle_message})(),
    )
    client = TestClient(app)
    res = client.post(
        "/api/v1/chat", headers={"Authorization": "Bearer s1"}, json={"message": "find food"}
    )
    assert res.status_code == 200
    body = res.json()
    assert body["response"] == "Here are restaurants."
    assert body["structured_blocks"][0]["type"] == "restaurants"


def test_conversation_history_returns_structured_blocks(monkeypatch) -> None:
    class FakeAuth:
        async def get_session(self, session_id):
            from genie_agent.services.auth_service import AuthSessionView

            return AuthSessionView(
                session_id=session_id, user_id="u1", session_type="customer", access_expires_at=None
            )

    monkeypatch.setattr(dependencies, "get_auth_service", lambda request=None: FakeAuth())
    app = create_app()

    cid = uuid4()
    now = "2026-01-01T00:00:00Z"

    async def fake_get_owned(self, *, conversation_id, user_id):
        from types import SimpleNamespace

        return SimpleNamespace(
            conversation_id=cid,
            title="t",
            status="active",
            created_at=now,
            updated_at=now,
            last_message_preview="x",
        )

    async def fake_list_messages(self, *, conversation_id, user_id, limit=100):
        from types import SimpleNamespace

        return [
            SimpleNamespace(
                role="assistant",
                content="hi",
                created_at=now,
                structured_blocks=[{"type": "menu", "dishes": [{"id": "D1", "name": "Paneer"}]}],
            )
        ]

    fake_svc = type("Svc", (), {"get_owned": fake_get_owned, "list_messages": fake_list_messages})()
    monkeypatch.setattr(
        "genie_agent.api.routes.chat._conversation_service", lambda request: fake_svc
    )
    client = TestClient(app)
    res = client.get(f"/api/v1/conversations/{cid}", headers={"Authorization": "Bearer s1"})
    assert res.status_code == 200
    body = res.json()
    assert body["messages"][0]["structured_blocks"][0]["type"] == "menu"
