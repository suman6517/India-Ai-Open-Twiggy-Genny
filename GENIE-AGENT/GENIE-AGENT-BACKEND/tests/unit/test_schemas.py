"""Schema tests (scaffold)."""

from genie_agent.schemas.chat import ChatRequest


def test_chat_request_requires_message() -> None:
    request = ChatRequest(message="hi")
    assert request.message == "hi"
