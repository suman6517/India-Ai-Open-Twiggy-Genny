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


def _user_payload() -> dict[str, object]:
    return {
        "success": True,
        "message": "User profile retrieved successfully",
        "data": {
            "id": "11111111-1111-1111-1111-111111111111",
            "email": "user@example.com",
            "displayName": "Test User",
            "phone": "+919999999999",
            "dietType": "VEG",
            "city": "Bengaluru",
            "budgetLimit": 500.00,
            "confirmationThreshold": 2000.00,
        },
    }


def _address_payload(*, default: bool = True) -> dict[str, object]:
    return {
        "success": True,
        "message": "ok",
        "data": {
            "id": "22222222-2222-2222-2222-222222222222",
            "label": "HOME",
            "line1": "12 Main St",
            "line2": None,
            "city": "Bengaluru",
            "state": "KA",
            "postalCode": "560001",
            "lat": 12.971,
            "lng": 77.594,
            "contactPhone": "+919999999999",
            "isDefault": default,
        },
    }


async def _tools(mcp):  # type: ignore[no-untyped-def]
    async with Client(mcp) as client:
        return await client.list_tools()


@pytest.mark.parametrize(
    "tool_name",
    [
        "get_current_user",
        "update_preferences",
        "list_addresses",
        "create_address",
        "update_address",
        "set_default_address",
    ],
)
async def test_new_tools_registered(tool_name: str) -> None:
    mcp = create_mcp(_make_settings())
    tools = await _tools(mcp)
    names = {t.name for t in tools}
    assert tool_name in names
    tool = next(t for t in tools if t.name == tool_name)
    schema = getattr(tool, "input_schema", None) or getattr(tool, "inputSchema", None) or {}
    props = schema.get("properties", {})
    # no token/userId leaks in schema
    assert "token" not in props
    assert "authorization" not in props
    assert "userId" not in props


async def test_get_current_user_calls_backend(monkeypatch: pytest.MonkeyPatch) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["auth"] = request.headers.get("authorization")
        return httpx.Response(200, json=_user_payload())

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer tok-a"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        result = await client.call_tool("get_current_user", {})

    assert seen == {"method": "GET", "path": "/api/v1/users/me", "auth": "Bearer tok-a"}
    assert result.structured_content["email"] == "user@example.com"
    assert "password" not in str(result.structured_content).lower()


async def test_get_current_user_requires_auth(monkeypatch: pytest.MonkeyPatch) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr("mcp_server.server.middleware.get_http_headers", lambda include=None: {})

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Authentication required"):
            await client.call_tool("get_current_user", {})


async def test_update_preferences_read_merge_write_and_auth(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    seen: list[dict[str, object]] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append(
            {
                "method": request.method,
                "path": request.url.path,
                "auth": request.headers.get("authorization"),
                "json": None if request.method == "GET" else request.read().decode(),
            }
        )
        if request.method == "GET":
            return httpx.Response(200, json=_user_payload())
        return httpx.Response(
            200, json={**_user_payload(), "data": {**_user_payload()["data"], "dietType": "EGG"}}
        )  # type: ignore[index]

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
            "update_preferences", {"confirmUpdate": True, "dietType": "EGG"}
        )

    assert [s["method"] for s in seen] == ["GET", "PUT"]
    assert all(s["path"] == "/api/v1/users/me" for s in seen)
    assert all(s["auth"] == "Bearer tok-b" for s in seen)
    put_body = json.loads(seen[1]["json"])  # type: ignore[arg-type]
    assert put_body["dietType"] == "EGG"
    assert put_body["city"] == "Bengaluru"  # preserved
    assert put_body["confirmationThreshold"] == 2000.0
    assert put_body["budgetLimit"] == 500.0
    assert result.structured_content["dietType"] == "EGG"


async def test_update_preferences_requires_confirm(monkeypatch: pytest.MonkeyPatch) -> None:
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
            await client.call_tool(
                "update_preferences", {"confirmUpdate": False, "dietType": "VEG"}
            )


async def test_update_preferences_no_retry_on_put_timeout(monkeypatch: pytest.MonkeyPatch) -> None:
    calls = {"count": 0}

    def handler(request: httpx.Request) -> httpx.Response:
        calls["count"] += 1
        if request.method == "GET":
            return httpx.Response(200, json=_user_payload())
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
        with pytest.raises(ToolError):
            await client.call_tool("update_preferences", {"confirmUpdate": True, "dietType": "EGG"})

    # GET + one PUT attempt only (no retry)
    assert calls["count"] == 2


async def test_list_addresses_calls_backend(monkeypatch: pytest.MonkeyPatch) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["auth"] = request.headers.get("authorization")
        return httpx.Response(
            200, json={"success": True, "message": "ok", "data": [_address_payload()["data"]]}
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
        result = await client.call_tool("list_addresses", {})

    assert seen == {"method": "GET", "path": "/api/v1/users/me/addresses", "auth": "Bearer tok"}
    assert result.structured_content["totalAddresses"] == 1
    assert result.structured_content["addresses"][0]["label"] == "HOME"


async def test_create_address_posts_body(monkeypatch: pytest.MonkeyPatch) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["auth"] = request.headers.get("authorization")
        seen["body"] = request.read().decode()
        return httpx.Response(201, json=_address_payload(default=False))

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
            "create_address", {"line1": "12 Main St", "city": "Bengaluru", "label": "HOME"}
        )

    assert seen["method"] == "POST"
    assert seen["path"] == "/api/v1/users/me/addresses"
    assert seen["auth"] == "Bearer tok"
    body = json.loads(str(seen["body"]))
    assert body["line1"] == "12 Main St"
    assert body["isDefault"] is False
    assert result.structured_content["created"] is True
    assert "id" in result.structured_content["address"]


async def test_update_address_puts_to_id(monkeypatch: pytest.MonkeyPatch) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["body"] = request.read().decode()
        return httpx.Response(200, json=_address_payload())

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
            "update_address",
            {"addressId": "22222222-2222-2222-2222-222222222222", "line1": "New", "city": "BLR"},
        )

    assert seen["method"] == "PUT"
    assert seen["path"] == "/api/v1/users/me/addresses/22222222-2222-2222-2222-222222222222"
    assert '"line1":"New"' in str(seen["body"])
    assert result.structured_content["updated"] is True


async def test_set_default_address_patches(monkeypatch: pytest.MonkeyPatch) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["auth"] = request.headers.get("authorization")
        return httpx.Response(200, json=_address_payload(default=True))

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
            "set_default_address", {"addressId": "22222222-2222-2222-2222-222222222222"}
        )

    assert seen == {
        "method": "PATCH",
        "path": "/api/v1/users/me/addresses/22222222-2222-2222-2222-222222222222/default",
        "auth": "Bearer tok",
    }
    assert result.structured_content["defaultUpdated"] is True


@pytest.mark.parametrize(
    ("tool_name", "args"),
    [
        ("list_addresses", {}),
        ("create_address", {"line1": "x", "city": "BLR"}),
        (
            "update_address",
            {"addressId": "22222222-2222-2222-2222-222222222222", "line1": "x", "city": "BLR"},
        ),
        ("set_default_address", {"addressId": "22222222-2222-2222-2222-222222222222"}),
    ],
)
async def test_address_tools_require_auth(
    monkeypatch: pytest.MonkeyPatch, tool_name: str, args: dict[str, object]
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called without auth")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr("mcp_server.server.middleware.get_http_headers", lambda include=None: {})

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Authentication required"):
            await client.call_tool(tool_name, args)


@pytest.mark.parametrize("status_code", [401, 403, 404, 500])
async def test_get_current_user_maps_backend_errors(
    monkeypatch: pytest.MonkeyPatch, status_code: int
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(status_code, json={"message": "err", "detail": "secret"})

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
            await client.call_tool("get_current_user", {})


async def test_create_address_no_retry_on_timeout(monkeypatch: pytest.MonkeyPatch) -> None:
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
        with pytest.raises(ToolError):
            await client.call_tool("create_address", {"line1": "x", "city": "BLR"})

    assert calls["count"] == 1


async def test_update_address_invalid_uuid_rejected(monkeypatch: pytest.MonkeyPatch) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("should not call backend")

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
                "update_address", {"addressId": "bad", "line1": "x", "city": "BLR"}
            )


async def test_cross_user_isolation_uses_request_token(monkeypatch: pytest.MonkeyPatch) -> None:
    """Each call forwards the current request's token (no shared token state)."""
    seen_auth: list[str | None] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen_auth.append(request.headers.get("authorization"))
        return httpx.Response(200, json=_user_payload())

    # simulate two different requests by changing middleware return per call
    tokens = iter(
        [
            {"authorization": "Bearer user-a"},
            {"authorization": "Bearer user-b"},
        ]
    )

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda s: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers", lambda include=None: next(tokens)
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        await client.call_tool("get_current_user", {})
        await client.call_tool("get_current_user", {})

    assert seen_auth == ["Bearer user-a", "Bearer user-b"]
