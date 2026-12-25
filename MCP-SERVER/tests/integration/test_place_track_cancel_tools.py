from __future__ import annotations

import json

import httpx
import pytest
from fastmcp import Client
from fastmcp.exceptions import ToolError

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.config.settings import Settings
from mcp_server.server.app import create_mcp

ADDRESS_ID = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
CONFIRMATION_ID = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
ORDER_ID = "11111111-1111-1111-1111-111111111111"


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


def _place_order_response() -> dict[str, object]:
    return {
        "success": True,
        "message": "Order placed successfully",
        "data": {
            "checkoutId": "cccccccc-cccc-cccc-cccc-cccccccccccc",
            "cartId": "22222222-2222-2222-2222-222222222222",
            "orders": [
                {
                    "orderId": ORDER_ID,
                    "checkoutId": "cccccccc-cccc-cccc-cccc-cccccccccccc",
                    "restaurantId": "r1",
                    "restaurantName": "Spice Hub",
                    "status": "PLACED",
                    "paymentStatus": "NOT_REQUIRED",
                    "itemTotal": 240.0,
                    "deliveryFee": 30.0,
                    "taxes": 12.0,
                    "discountTotal": 0.0,
                    "grandTotal": 282.0,
                    "currency": "INR",
                    "placedAt": "2026-03-13T10:20:30Z",
                    "cancelledAt": None,
                    "cancelReason": None,
                    "deliveryAddress": None,
                    "items": [],
                    "statusHistory": [],
                }
            ],
            "itemTotal": 240.0,
            "deliveryFee": 30.0,
            "taxes": 12.0,
            "grandTotal": 282.0,
            "currency": "INR",
            "createdAt": "2026-03-13T10:20:30Z",
        },
    }


def _tracking_response(
    *, status: str = "PLACED", history: list[dict[str, object]] | None = None
) -> dict[str, object]:
    return {
        "success": True,
        "message": "Order tracking retrieved successfully",
        "data": {
            "orderId": ORDER_ID,
            "checkoutId": "cccccccc-cccc-cccc-cccc-cccccccccccc",
            "restaurantId": "r1",
            "restaurantName": "Spice Hub",
            "status": status,
            "statusHistory": history
            if history is not None
            else [
                {
                    "fromStatus": None,
                    "toStatus": status,
                    "actorType": "CUSTOMER",
                    "note": "Order placed by customer",
                    "changedAt": "2026-03-13T10:20:30Z",
                }
            ],
        },
    }


def _cancel_response(*, status: str = "CANCELLED") -> dict[str, object]:
    return {
        "success": True,
        "message": "Order cancelled successfully",
        "data": {
            "order": {
                "orderId": ORDER_ID,
                "checkoutId": "cccccccc-cccc-cccc-cccc-cccccccccccc",
                "restaurantId": "r1",
                "restaurantName": "Spice Hub",
                "status": status,
                "paymentStatus": "NOT_REQUIRED",
                "itemTotal": 240.0,
                "deliveryFee": 30.0,
                "taxes": 12.0,
                "discountTotal": 0.0,
                "grandTotal": 282.0,
                "currency": "INR",
                "placedAt": "2026-03-13T10:20:30Z",
                "cancelledAt": "2026-03-13T10:25:30Z" if status == "CANCELLED" else None,
                "cancelReason": "Changed my mind" if status == "CANCELLED" else None,
                "deliveryAddress": None,
                "items": [],
                "statusHistory": [],
            },
            "refund": None,
        },
    }


async def test_place_track_cancel_tools_registered() -> None:
    mcp = create_mcp(_make_settings())

    async with Client(mcp) as client:
        tools = await client.list_tools()

    names = {tool.name for tool in tools}
    assert {"place_order", "track_order", "cancel_order"}.issubset(names)

    place = next(tool for tool in tools if tool.name == "place_order")
    place_props = place.input_schema.get("properties", {})
    assert {"addressId", "confirmationId", "confirm"}.issubset(place_props.keys())
    assert "token" not in place_props
    assert "userId" not in place_props
    assert "explicit" in (place.description or "").lower()
    assert "do not retry" in (place.description or "").lower()

    track = next(tool for tool in tools if tool.name == "track_order")
    assert "orderId" in track.input_schema.get("properties", {})
    assert "token" not in track.input_schema.get("properties", {})
    assert "do not invent" in (track.description or "").lower()

    cancel = next(tool for tool in tools if tool.name == "cancel_order")
    cancel_props = cancel.input_schema.get("properties", {})
    assert "orderId" in cancel_props
    assert "reason" in cancel_props
    assert "token" not in cancel_props
    assert "do not retry" in (cancel.description or "").lower()


async def test_place_order_tool_calls_backend_and_returns_structured_output(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["authorization"] = request.headers.get("authorization")
        seen["body"] = request.content.decode("utf-8")
        return httpx.Response(200, json=_place_order_response())

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer user-token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        result = await client.call_tool(
            "place_order",
            {"addressId": ADDRESS_ID, "confirmationId": CONFIRMATION_ID, "confirm": True},
        )

    assert seen["method"] == "POST"
    assert seen["path"] == "/api/v1/checkout/confirm"
    assert seen["authorization"] == "Bearer user-token"
    assert f'"addressId":"{ADDRESS_ID}"' in str(seen["body"])
    assert f'"confirmationId":"{CONFIRMATION_ID}"' in str(seen["body"])
    assert '"confirm":true' in str(seen["body"]).replace(" ", "").lower()
    structured = result.structured_content
    assert structured["order_placed"] is True
    assert structured["checkoutId"] == "cccccccc-cccc-cccc-cccc-cccccccccccc"
    assert structured["orders"][0]["status"] == "PLACED"
    assert "token" not in str(structured).lower()


async def test_place_order_tool_rejects_confirm_false_before_backend(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called when confirm is false")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Explicit user confirmation is required"):
            await client.call_tool(
                "place_order",
                {"addressId": ADDRESS_ID, "confirmationId": CONFIRMATION_ID, "confirm": False},
            )


async def test_place_order_tool_requires_confirmation_id(monkeypatch: pytest.MonkeyPatch) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called for invalid input")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Invalid place_order input|confirmationId"):
            await client.call_tool(
                "place_order",
                {"addressId": ADDRESS_ID, "confirm": True},
            )


@pytest.mark.parametrize(
    ("payload", "message"),
    [
        ({"message": "Checkout confirmation is invalid"}, "invalid"),
        ({"message": "Checkout confirmation has expired"}, "expired"),
        ({"message": "Address does not match checkout confirmation"}, "(?i)address"),
        ({"message": "Cart version changed after preview"}, "version"),
        ({"message": "Cart was modified after preview"}, "modified"),
    ],
)
async def test_place_order_tool_maps_confirmation_conflicts(
    monkeypatch: pytest.MonkeyPatch,
    payload: dict[str, object],
    message: str,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(409, json=payload)

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match=message):
            await client.call_tool(
                "place_order",
                {"addressId": ADDRESS_ID, "confirmationId": CONFIRMATION_ID, "confirm": True},
            )


async def test_place_order_tool_maps_ownership_violation(monkeypatch: pytest.MonkeyPatch) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(403, json={"message": "Access denied"})

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Access denied"):
            await client.call_tool(
                "place_order",
                {"addressId": ADDRESS_ID, "confirmationId": CONFIRMATION_ID, "confirm": True},
            )


async def test_place_order_tool_timeout_is_not_retried(monkeypatch: pytest.MonkeyPatch) -> None:
    calls = 0

    def handler(request: httpx.Request) -> httpx.Response:
        nonlocal calls
        calls += 1
        raise httpx.ReadTimeout("timed out", request=request)

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="timed out"):
            await client.call_tool(
                "place_order",
                {"addressId": ADDRESS_ID, "confirmationId": CONFIRMATION_ID, "confirm": True},
            )

    assert calls == 1


async def test_track_order_tool_calls_backend_and_returns_status(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["authorization"] = request.headers.get("authorization")
        return httpx.Response(200, json=_tracking_response(status="PREPARING"))

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer user-token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        result = await client.call_tool("track_order", {"orderId": ORDER_ID})

    assert seen == {
        "method": "GET",
        "path": f"/api/v1/orders/{ORDER_ID}/tracking",
        "authorization": "Bearer user-token",
    }
    assert result.structured_content["status"] == "PREPARING"
    assert result.structured_content["orderId"] == ORDER_ID
    assert "token" not in str(result.structured_content).lower()


@pytest.mark.parametrize(
    "status",
    ["PLACED", "ACCEPTED", "PREPARING", "OUT_FOR_DELIVERY", "DELIVERED", "CANCELLED", "REJECTED"],
)
async def test_track_order_tool_preserves_supported_statuses(
    monkeypatch: pytest.MonkeyPatch,
    status: str,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json=_tracking_response(status=status, history=[]))

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        result = await client.call_tool("track_order", {"orderId": ORDER_ID})

    assert result.structured_content["status"] == status


async def test_track_order_tool_rejects_invalid_order_id(monkeypatch: pytest.MonkeyPatch) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("backend should not be called for invalid order id")

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Invalid track_order input|orderId"):
            await client.call_tool("track_order", {"orderId": "not-a-uuid"})


async def test_track_order_tool_maps_not_found_unauthorized_and_backend_error(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(404, json={"message": "Order not found"})

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Order not found"):
            await client.call_tool("track_order", {"orderId": ORDER_ID})


async def test_track_order_tool_cross_user_isolation_uses_request_token(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    seen_auth: list[str | None] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen_auth.append(request.headers.get("authorization"))
        if request.headers.get("authorization") == "Bearer user-a":
            return httpx.Response(200, json=_tracking_response(status="PLACED"))
        return httpx.Response(404, json={"message": "Order not found"})

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    mcp = create_mcp(_make_settings())

    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer user-a"},
    )
    async with Client(mcp) as client:
        ok = await client.call_tool("track_order", {"orderId": ORDER_ID})
    assert ok.structured_content["status"] == "PLACED"

    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer user-b"},
    )
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Order not found"):
            await client.call_tool("track_order", {"orderId": ORDER_ID})

    assert seen_auth == ["Bearer user-a", "Bearer user-b"]


async def test_track_order_tool_handles_missing_tracking_information(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            200,
            json={
                "success": True,
                "message": "ok",
                "data": {
                    "orderId": ORDER_ID,
                    "checkoutId": None,
                    "restaurantId": None,
                    "restaurantName": None,
                    "status": "PLACED",
                    "statusHistory": [],
                },
            },
        )

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        result = await client.call_tool("track_order", {"orderId": ORDER_ID})

    assert result.structured_content["status"] == "PLACED"
    assert result.structured_content["statusHistory"] == []
    assert result.structured_content["restaurantName"] is None


async def test_cancel_order_tool_calls_backend_and_returns_structured_output(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["authorization"] = request.headers.get("authorization")
        seen["body"] = request.content.decode("utf-8")
        return httpx.Response(200, json=_cancel_response())

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer user-token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        result = await client.call_tool(
            "cancel_order",
            {"orderId": ORDER_ID, "reason": "Changed my mind"},
        )

    assert seen["method"] == "POST"
    assert seen["path"] == f"/api/v1/orders/{ORDER_ID}/cancel"
    assert seen["authorization"] == "Bearer user-token"
    body = json.loads(str(seen["body"]))
    assert body == {"reason": "Changed my mind"}
    assert result.structured_content["cancelled"] is True
    assert result.structured_content["order"]["status"] == "CANCELLED"


@pytest.mark.parametrize(
    ("status_code", "payload", "message"),
    [
        (409, {"message": "Order can no longer be cancelled"}, "no longer be cancelled"),
        (409, {"message": "Order already cancelled"}, "already cancelled"),
        (404, {"message": "Order not found"}, "Order not found"),
        (401, {"message": "Unauthorized"}, "Unauthorized"),
        (403, {"message": "Access denied"}, "Access denied"),
    ],
)
async def test_cancel_order_tool_maps_backend_errors(
    monkeypatch: pytest.MonkeyPatch,
    status_code: int,
    payload: dict[str, object],
    message: str,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(status_code, json=payload)

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match=message):
            await client.call_tool("cancel_order", {"orderId": ORDER_ID})


async def test_cancel_order_tool_does_not_retry_on_timeout(monkeypatch: pytest.MonkeyPatch) -> None:
    calls = 0

    def handler(request: httpx.Request) -> httpx.Response:
        nonlocal calls
        calls += 1
        raise httpx.ReadTimeout("timed out", request=request)

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="timed out"):
            await client.call_tool("cancel_order", {"orderId": ORDER_ID})

    assert calls == 1


async def test_cancel_order_tool_cross_user_isolation_uses_request_token(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    seen_auth: list[str | None] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen_auth.append(request.headers.get("authorization"))
        if request.headers.get("authorization") == "Bearer user-a":
            return httpx.Response(200, json=_cancel_response())
        return httpx.Response(404, json={"message": "Order not found"})

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    mcp = create_mcp(_make_settings())

    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer user-a"},
    )
    async with Client(mcp) as client:
        ok = await client.call_tool("cancel_order", {"orderId": ORDER_ID})
    assert ok.structured_content["cancelled"] is True

    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer user-b"},
    )
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Order not found"):
            await client.call_tool("cancel_order", {"orderId": ORDER_ID})

    assert seen_auth == ["Bearer user-a", "Bearer user-b"]


async def test_cancel_order_tool_rejects_backend_response_not_confirming_cancellation(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json=_cancel_response(status="PLACED"))

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="did not confirm order cancellation"):
            await client.call_tool("cancel_order", {"orderId": ORDER_ID})


async def test_place_order_tool_connection_error_is_not_retried(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    calls = 0

    def handler(request: httpx.Request) -> httpx.Response:
        nonlocal calls
        calls += 1
        raise httpx.ConnectError("boom", request=request)

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="could not be reached"):
            await client.call_tool(
                "place_order",
                {"addressId": ADDRESS_ID, "confirmationId": CONFIRMATION_ID, "confirm": True},
            )

    assert calls == 1


async def test_track_order_tool_maps_unauthorized_and_5xx(monkeypatch: pytest.MonkeyPatch) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(401, json={"message": "Unauthorized"})

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError, match="Unauthorized"):
            await client.call_tool("track_order", {"orderId": ORDER_ID})

    def handler_500(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(500, json={"message": "SQL exploded", "secret": "x"})

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler_500)
    )
    mcp2 = create_mcp(_make_settings())
    async with Client(mcp2) as client:
        with pytest.raises(ToolError) as exc_info:
            await client.call_tool("track_order", {"orderId": ORDER_ID})
    assert "SQL exploded" not in str(exc_info.value)


async def test_cancel_order_tool_allows_optional_reason(monkeypatch: pytest.MonkeyPatch) -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["body"] = request.content.decode("utf-8")
        return httpx.Response(200, json=_cancel_response())

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        result = await client.call_tool("cancel_order", {"orderId": ORDER_ID})

    assert seen["body"] in ("{}", "")
    assert result.structured_content["cancelled"] is True


async def test_place_order_tool_does_not_retry_on_server_error(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    calls = 0

    def handler(_request: httpx.Request) -> httpx.Response:
        nonlocal calls
        calls += 1
        return httpx.Response(500, json={"message": "temporary"})

    monkeypatch.setattr(
        "mcp_server.server.app.create_backend_client", lambda settings: _make_client(handler)
    )
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token"},
    )

    mcp = create_mcp(_make_settings())
    async with Client(mcp) as client:
        with pytest.raises(ToolError):
            await client.call_tool(
                "place_order",
                {"addressId": ADDRESS_ID, "confirmationId": CONFIRMATION_ID, "confirm": True},
            )

    assert calls == 1
