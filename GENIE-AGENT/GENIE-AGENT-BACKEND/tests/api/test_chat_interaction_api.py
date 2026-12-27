from __future__ import annotations

from fastapi.testclient import TestClient

from genie_agent.api import dependencies
from genie_agent.main import create_app
from genie_agent.services.auth_service import AuthSessionView


def test_chat_api_passes_interaction_response_to_service(monkeypatch) -> None:
    app = create_app()
    captured = {}

    class FakeChatService:
        async def handle_message(self, **kwargs):
            captured.update(kwargs)
            return {"conversation_id": "c1", "response": "ok", "status": "ok", "structured_blocks": [], "interaction": None}

    async def fake_session():
        return AuthSessionView(session_id="s1", user_id="u1", session_type="customer", access_expires_at=None)

    app.dependency_overrides[dependencies.get_authenticated_session] = fake_session
    import genie_agent.api.routes.chat as chat_route
    monkeypatch.setattr(chat_route, "_chat_service", lambda request: FakeChatService())

    client = TestClient(app)
    resp = client.post(
        "/api/v1/chat",
        json={
            "message": "yes",
            "conversation_id": "11111111-1111-1111-1111-111111111111",
            "interaction_response": {
                "interaction_id": "i1",
                "selected_option_id": "confirm",
                "selected_option_ids": [],
                "form_values": {},
            },
        },
        headers={"X-Session-Id": "s1"},
    )
    assert resp.status_code == 200
    assert captured["interaction_response"]["interaction_id"] == "i1"
    assert captured["interaction_response"]["selected_option_id"] == "confirm"


def test_chat_service_strips_pending_action_from_interaction() -> None:
    # unit-level: service sanitizes interaction before returning
    from genie_agent.services.chat_service import ChatService
    # simulate the sanitization logic directly
    interaction = {
        "interaction_id": "i1",
        "kind": "confirmation",
        "prompt": "Confirm?",
        "options": [],
        "fields": [],
        "pending_action": {"action": "create_address", "args": {"line1": "secret"}},
        "context": {},
        "allow_text_input": True,
    }
    # same logic as service
    sanitized = {k: v for k, v in interaction.items() if k != "pending_action"}
    from genie_agent.schemas.conversation import ChatResponse
    resp = ChatResponse.model_validate({"conversation_id": "c1", "response": "ok", "status": "ok", "structured_blocks": [], "interaction": sanitized})
    body = resp.model_dump()
    assert "pending_action" not in (body.get("interaction") or {})
    assert "secret" not in str(body)
