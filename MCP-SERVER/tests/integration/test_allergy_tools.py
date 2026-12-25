from __future__ import annotations

import json

import httpx
import pytest
from fastmcp import Client
from fastmcp.exceptions import ToolError

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.config.settings import Settings
from mcp_server.server.app import create_mcp


def _make_settings() -> Settings:
    return Settings(_env_file=None)


def _make_client(handler) -> BackendApiClient:  # type: ignore[no-untyped-def]
    return BackendApiClient(
        base_url="http://backend.test",
        timeout_seconds=5.0,
        max_connections=10,
        max_keepalive_connections=5,
        transport=httpx.MockTransport(handler),
    )


def _allergy_payload(allergens: list[str] | None = None) -> dict[str, object]:
    return {
        "success": True,
        "message": "User allergies retrieved successfully",
        "data": {"allergens": ["DAIRY", "PEANUT"] if allergens is None else allergens},
    }


async def _tools(mcp):  # type: ignore[no-untyped-def]
    async with Client(mcp) as client:
        return await client.list_tools()


@pytest.mark.parametrize("tool_name", ["get_allergy_profile", "update_allergy_profile"])
async def test_allergy_tools_registered(tool_name: str) -> None:
    mcp = create_mcp(_make_settings())
    tools = await _tools(mcp)
    names = {t.name for t in tools}
    assert tool_name in names
    tool = next(t for t in tools if t.name == tool_name)
    schema = getattr(tool, "input_schema", None) or getattr(tool, "inputSchema", None) or {}
    props = schema.get("properties", {})
    assert "token" not in props
    assert "authorization" not in props
    assert "userId" not in props


async def test_get_allergy_profile_populated(monkeypatch: pytest.MonkeyPatch) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["auth"] = request.headers.get("authorization")
        return httpx.Response(200, json=_allergy_payload())

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok-a"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        result = await client.call_tool("get_allergy_profile", {})

    assert seen == {"method": "GET", "path": "/api/v1/users/me/allergies", "auth": "Bearer tok-a"}
    assert result.structured_content["allergens"] == ["DAIRY", "PEANUT"]


async def test_get_allergy_profile_empty(monkeypatch: pytest.MonkeyPatch) -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json=_allergy_payload([]))

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        result = await client.call_tool("get_allergy_profile", {})

    assert result.structured_content["allergens"] == []


async def test_update_allergy_profile_success(monkeypatch: pytest.MonkeyPatch) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["auth"] = request.headers.get("authorization")
        seen["body"] = json.loads(request.read().decode())
        return httpx.Response(
            200,
            json={
                "success": True,
                "message": "User allergies updated successfully",
                "data": {"allergens": ["DAIRY", "PEANUT", "SHELLFISH"]},
            },
        )

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok-b"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        result = await client.call_tool(
            "update_allergy_profile",
            {"allergens": ["PEANUT", "DAIRY", "SHELLFISH"], "confirmUpdate": True},
        )

    assert seen["method"] == "PUT"
    assert seen["path"] == "/api/v1/users/me/allergies"
    assert seen["auth"] == "Bearer tok-b"
    assert seen["body"] == {"allergens": ["PEANUT", "DAIRY", "SHELLFISH"]}
    assert result.structured_content["allergens"] == ["DAIRY", "PEANUT", "SHELLFISH"]


async def test_update_allergy_profile_clear_empty_list(monkeypatch: pytest.MonkeyPatch) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["body"] = json.loads(request.read().decode())
        return httpx.Response(
            200,
            json={
                "success": True,
                "message": "User allergies updated successfully",
                "data": {"allergens": []},
            },
        )

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        result = await client.call_tool(
            "update_allergy_profile", {"allergens": [], "confirmUpdate": True}
        )

    assert seen["body"] == {"allergens": []}
    assert result.structured_content["allergens"] == []


async def test_update_allergy_profile_rejects_invalid_enum_no_backend_call(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called for invalid allergen")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Unsupported allergen"):
            await client.call_tool(
                "update_allergy_profile",
                {"allergens": ["PEANUT", "LATEX"], "confirmUpdate": True},
            )


async def test_update_allergy_profile_rejects_duplicates_no_backend_call(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called for duplicates")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Duplicate allergen"):
            await client.call_tool(
                "update_allergy_profile",
                {"allergens": ["PEANUT", "peanut"], "confirmUpdate": True},
            )


async def test_update_allergy_profile_rejects_null_no_backend_call(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called for null element")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError):
            await client.call_tool(
                "update_allergy_profile",
                {"allergens": ["PEANUT", None], "confirmUpdate": True},
            )


async def test_update_allergy_profile_rejects_unknown_field_no_backend_call(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called for unknown field")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError):
            await client.call_tool(
                "update_allergy_profile",
                {"allergens": ["PEANUT"], "confirmUpdate": True, "userId": "x"},
            )


async def test_update_allergy_profile_rejects_missing_confirmation(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called when confirmation missing")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError):
            await client.call_tool("update_allergy_profile", {"allergens": ["PEANUT"]})


async def test_update_allergy_profile_rejects_confirm_false_no_backend_call(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called when confirmUpdate is false")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Explicit confirmation is required"):
            await client.call_tool(
                "update_allergy_profile", {"allergens": ["PEANUT"], "confirmUpdate": False}
            )


async def test_get_allergy_profile_requires_auth(monkeypatch: pytest.MonkeyPatch) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr("mcp_server.server.middleware.get_http_headers", lambda include=None: {})

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Authentication required"):
            await client.call_tool("get_allergy_profile", {})


@pytest.mark.parametrize(
    ("status_code", "expected_message"),
    [
        (401, "backend msg"),
        (403, "backend msg"),
        (404, "backend msg"),
        (500, "The backend service is currently unavailable."),
    ],
)
async def test_get_allergy_profile_maps_backend_errors(
    monkeypatch: pytest.MonkeyPatch, status_code: int, expected_message: str
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(status_code, json={"success": False, "message": "backend msg"})

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match=expected_message):
            await client.call_tool("get_allergy_profile", {})


async def test_update_allergy_profile_maps_400(monkeypatch: pytest.MonkeyPatch) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(400, json={"success": False, "message": "Duplicate allergen: PEANUT"})

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Duplicate allergen"):
            await client.call_tool(
                "update_allergy_profile", {"allergens": ["PEANUT"], "confirmUpdate": True}
            )


async def test_update_allergy_profile_timeout_no_retry(monkeypatch: pytest.MonkeyPatch) -> None:
    calls = {"count": 0}

    def handler(request: httpx.Request) -> httpx.Response:
        calls["count"] += 1
        raise httpx.ReadTimeout("timeout", request=request)

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="timed out"):
            await client.call_tool(
                "update_allergy_profile", {"allergens": ["PEANUT"], "confirmUpdate": True}
            )

    assert calls["count"] == 1


async def test_update_allergy_profile_connection_error_no_retry(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    calls = {"count": 0}

    def handler(request: httpx.Request) -> httpx.Response:
        calls["count"] += 1
        raise httpx.ConnectError("boom", request=request)

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="could not be reached"):
            await client.call_tool(
                "update_allergy_profile", {"allergens": ["PEANUT"], "confirmUpdate": True}
            )

    assert calls["count"] == 1


async def test_allergy_tools_cross_user_isolation(monkeypatch: pytest.MonkeyPatch) -> None:
    seen_auth: list[str | None] = []
    current = {"token": "Bearer token-user-a"}

    def handler(request: httpx.Request) -> httpx.Response:
        seen_auth.append(request.headers.get("authorization"))
        if request.method == "GET":
            allergens = (
                ["PEANUT"]
                if request.headers.get("authorization") == "Bearer token-user-a"
                else ["SHELLFISH"]
            )
            return httpx.Response(200, json=_allergy_payload(allergens))
        body = json.loads(request.read().decode())
        return httpx.Response(
            200,
            json={"success": True, "message": "ok", "data": {"allergens": body["allergens"]}},
        )

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": current["token"]},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        first = await client.call_tool("get_allergy_profile", {})
        current["token"] = "Bearer token-user-b"
        second = await client.call_tool("get_allergy_profile", {})
        await client.call_tool(
            "update_allergy_profile", {"allergens": ["DAIRY"], "confirmUpdate": True}
        )

    assert first.structured_content["allergens"] == ["PEANUT"]
    assert second.structured_content["allergens"] == ["SHELLFISH"]
    assert seen_auth == ["Bearer token-user-a", "Bearer token-user-b", "Bearer token-user-b"]
