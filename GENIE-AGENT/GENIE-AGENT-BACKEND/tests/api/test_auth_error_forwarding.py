from __future__ import annotations

import httpx
import pytest

from genie_agent.services.spring_auth_client import SpringAuthClient, SpringAuthClientError


@pytest.mark.asyncio
async def test_spring_auth_client_forwards_field_validation_details(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    real = httpx.AsyncClient

    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            400,
            json={
                "success": False,
                "message": "Validation failed",
                "errors": {
                    "password": (
                        "Password must contain uppercase, lowercase, digit and special characters"
                    )
                },
            },
        )

    class FakeAsyncClient:
        def __init__(self, *a, **k):
            self._client = real(transport=httpx.MockTransport(handler), base_url="http://test")

        async def __aenter__(self):
            return self._client

        async def __aexit__(self, exc_type, exc, tb):
            await self._client.aclose()

    monkeypatch.setattr(
        "genie_agent.services.spring_auth_client.httpx.AsyncClient", FakeAsyncClient
    )
    client = SpringAuthClient("http://test")

    with pytest.raises(SpringAuthClientError) as e:
        await client.register({"email": "a@b.com", "password": "@suman12345", "displayName": "A"})
    assert e.value.status_code == 400
    assert (
        e.value.message
        == "Password must contain uppercase, lowercase, digit and special characters"
    )
    assert e.value.details == {
        "password": ("Password must contain uppercase, lowercase, digit and special characters")
    }


@pytest.mark.asyncio
async def test_spring_auth_client_preserves_duplicate_email_message(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    real = httpx.AsyncClient

    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            409,
            json={
                "success": False,
                "message": "An account with this email already exists",
                "errors": {},
            },
        )

    class FakeAsyncClient:
        def __init__(self, *a, **k):
            self._client = real(transport=httpx.MockTransport(handler), base_url="http://test")

        async def __aenter__(self):
            return self._client

        async def __aexit__(self, exc_type, exc, tb):
            await self._client.aclose()

    monkeypatch.setattr(
        "genie_agent.services.spring_auth_client.httpx.AsyncClient", FakeAsyncClient
    )
    client = SpringAuthClient("http://test")

    with pytest.raises(SpringAuthClientError) as e:
        await client.register({"email": "a@b.com", "password": "GoodPass1@", "displayName": "A"})
    assert e.value.status_code == 409
    assert e.value.message == "An account with this email already exists"
