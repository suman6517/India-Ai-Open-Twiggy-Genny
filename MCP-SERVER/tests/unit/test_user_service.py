from __future__ import annotations

import asyncio

import pytest
from fastmcp.exceptions import ToolError

from mcp_server.clients.errors import BackendResponseError
from mcp_server.schemas.users import GetCurrentUserInput, UpdatePreferencesInput
from mcp_server.services.users import UserService


class _FakeUserClient:
    def __init__(self, get_response: object = None, put_response: object = None) -> None:
        self.get_response = get_response
        self.put_response = put_response
        self.get_calls: list[dict[str, object]] = []
        self.put_calls: list[dict[str, object]] = []

    async def get_current_user(self, *, token: str) -> object:
        self.get_calls.append({"token": token})
        return self.get_response

    async def update_current_user(self, *, token: str, json: dict[str, object]) -> object:
        self.put_calls.append({"token": token, "json": json})
        return self.put_response


def _user_data() -> dict[str, object]:
    return {
        "id": "11111111-1111-1111-1111-111111111111",
        "email": "user@example.com",
        "displayName": "Test User",
        "phone": "+919999999999",
        "dietType": "VEG",
        "city": "Bengaluru",
        "budgetLimit": 500.00,
        "confirmationThreshold": 2000.00,
    }


def test_get_current_user_returns_safe_output() -> None:
    client = _FakeUserClient(get_response={"success": True, "message": "ok", "data": _user_data()})
    service = UserService()

    result = asyncio.run(
        service.get_current_user(client=client, token="token-1", request=GetCurrentUserInput())  # type: ignore[arg-type]
    )

    assert client.get_calls == [{"token": "token-1"}]
    assert result.email == "user@example.com"
    assert result.dietType == "VEG"
    assert result.confirmationThreshold == 2000.00
    assert "credentials" in result.profile_notice.lower()


def test_get_current_user_rejects_bad_envelope() -> None:
    client = _FakeUserClient(get_response={"oops": True})
    service = UserService()
    with pytest.raises(BackendResponseError):
        asyncio.run(
            service.get_current_user(client=client, token="t", request=GetCurrentUserInput())  # type: ignore[arg-type]
        )


def test_update_preferences_requires_confirmation() -> None:
    client = _FakeUserClient(get_response={"success": True, "message": "ok", "data": _user_data()})
    service = UserService()
    req = UpdatePreferencesInput(confirmUpdate=False, dietType="VEG")

    with pytest.raises(ToolError, match="Explicit confirmation is required"):
        asyncio.run(service.update_preferences(client=client, token="t", request=req))  # type: ignore[arg-type]

    assert client.get_calls == []
    assert client.put_calls == []


def test_update_preferences_merges_omitted_fields_and_calls_put_once() -> None:
    current = _user_data()
    updated = {**current, "dietType": "EGG"}
    client = _FakeUserClient(
        get_response={"success": True, "message": "ok", "data": current},
        put_response={"success": True, "message": "ok", "data": updated},
    )
    service = UserService()
    req = UpdatePreferencesInput.model_validate({"confirmUpdate": True, "dietType": "EGG"})

    result = asyncio.run(service.update_preferences(client=client, token="tok", request=req))  # type: ignore[arg-type]

    assert len(client.get_calls) == 1
    assert len(client.put_calls) == 1
    assert client.put_calls[0]["token"] == "tok"
    body = client.put_calls[0]["json"]
    # omitted fields preserved from current profile
    assert body["city"] == "Bengaluru"
    assert body["budgetLimit"] == 500.0
    assert body["confirmationThreshold"] == 2000.0
    assert body["dietType"] == "EGG"
    assert result.dietType == "EGG"


def test_update_preferences_rejects_null_confirmation_threshold() -> None:
    client = _FakeUserClient(get_response={"success": True, "message": "ok", "data": _user_data()})
    service = UserService()
    req = UpdatePreferencesInput.model_validate(
        {"confirmUpdate": True, "confirmationThreshold": None}
    )

    with pytest.raises(ToolError, match="confirmationThreshold cannot be null"):
        asyncio.run(service.update_preferences(client=client, token="t", request=req))  # type: ignore[arg-type]

    assert client.put_calls == []
