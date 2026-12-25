from __future__ import annotations

import asyncio

import pytest
from fastmcp.exceptions import ToolError

from mcp_server.clients.errors import BackendResponseError
from mcp_server.schemas.allergies import GetAllergyProfileInput, UpdateAllergyProfileInput
from mcp_server.services.allergies import AllergyService


class _FakeAllergyClient:
    def __init__(self, get_response: object = None, put_response: object = None) -> None:
        self.get_response = get_response
        self.put_response = put_response
        self.get_calls: list[dict[str, object]] = []
        self.put_calls: list[dict[str, object]] = []

    async def get_allergy_profile(self, *, token: str) -> object:
        self.get_calls.append({"token": token})
        return self.get_response

    async def update_allergy_profile(self, *, token: str, json: dict[str, object]) -> object:
        self.put_calls.append({"token": token, "json": json})
        return self.put_response


def _allergy_data(allergens: list[str] | None = None) -> dict[str, object]:
    return {
        "allergens": ["DAIRY", "PEANUT"] if allergens is None else allergens,
    }


def test_get_allergy_profile_returns_backend_confirmed_list() -> None:
    client = _FakeAllergyClient(
        get_response={
            "success": True,
            "message": "User allergies retrieved successfully",
            "data": _allergy_data(),
        }
    )
    service = AllergyService()

    result = asyncio.run(
        service.get_allergy_profile(
            client=client, token="token-1", request=GetAllergyProfileInput()
        )  # type: ignore[arg-type]
    )

    assert client.get_calls == [{"token": "token-1"}]
    assert result.allergens == ["DAIRY", "PEANUT"]
    assert "undeclared allergen" in result.safety_notice.lower()


def test_get_allergy_profile_returns_empty_list() -> None:
    client = _FakeAllergyClient(
        get_response={"success": True, "message": "ok", "data": {"allergens": []}}
    )
    service = AllergyService()
    result = asyncio.run(
        service.get_allergy_profile(client=client, token="t", request=GetAllergyProfileInput())  # type: ignore[arg-type]
    )
    assert result.allergens == []


def test_get_allergy_profile_rejects_bad_envelope() -> None:
    client = _FakeAllergyClient(get_response={"oops": True})
    service = AllergyService()
    with pytest.raises(BackendResponseError):
        asyncio.run(
            service.get_allergy_profile(client=client, token="t", request=GetAllergyProfileInput())  # type: ignore[arg-type]
        )


def test_update_allergy_profile_requires_confirmation() -> None:
    client = _FakeAllergyClient()
    service = AllergyService()
    req = UpdateAllergyProfileInput(confirmUpdate=False, allergens=["PEANUT"])

    with pytest.raises(ToolError, match="Explicit confirmation is required"):
        asyncio.run(service.update_allergy_profile(client=client, token="t", request=req))  # type: ignore[arg-type]

    assert client.get_calls == []
    assert client.put_calls == []


def test_update_allergy_profile_calls_backend_once() -> None:
    client = _FakeAllergyClient(
        put_response={
            "success": True,
            "message": "User allergies updated successfully",
            "data": {"allergens": ["DAIRY", "PEANUT", "SHELLFISH"]},
        }
    )
    service = AllergyService()
    req = UpdateAllergyProfileInput(confirmUpdate=True, allergens=["PEANUT", "DAIRY", "SHELLFISH"])

    result = asyncio.run(service.update_allergy_profile(client=client, token="tok", request=req))  # type: ignore[arg-type]

    assert client.put_calls == [
        {"token": "tok", "json": {"allergens": ["PEANUT", "DAIRY", "SHELLFISH"]}}
    ]
    assert result.allergens == ["DAIRY", "PEANUT", "SHELLFISH"]


def test_update_allergy_profile_clears_with_confirmed_empty_list() -> None:
    client = _FakeAllergyClient(
        put_response={
            "success": True,
            "message": "User allergies updated successfully",
            "data": {"allergens": []},
        }
    )
    service = AllergyService()
    req = UpdateAllergyProfileInput(confirmUpdate=True, allergens=[])

    result = asyncio.run(service.update_allergy_profile(client=client, token="tok", request=req))  # type: ignore[arg-type]

    assert client.put_calls == [{"token": "tok", "json": {"allergens": []}}]
    assert result.allergens == []
