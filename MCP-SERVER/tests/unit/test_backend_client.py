from __future__ import annotations

import asyncio

import httpx
import pytest

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.clients.errors import (
    BackendAuthenticationError,
    BackendAuthorizationError,
    BackendBadRequestError,
    BackendConflictError,
    BackendConnectionError,
    BackendNotFoundError,
    BackendRateLimitError,
    BackendResponseError,
    BackendTimeoutError,
    BackendUnavailableError,
    BackendValidationError,
)


def test_backend_client_sends_authorization_per_request() -> None:
    seen: list[str | None] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append(request.headers.get("authorization"))
        return httpx.Response(200, json={"ok": True})

    async def _run() -> None:
        client = BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        )
        await client.start()
        try:
            await client.get("/api/v1/cart", token="token-a")
            await client.get("/api/v1/cart", token="token-b")
        finally:
            await client.close()

    asyncio.run(_run())

    assert seen == ["Bearer token-a", "Bearer token-b"]


def test_backend_client_isolates_concurrent_user_tokens() -> None:
    seen: list[tuple[str, str | None]] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append((request.url.path, request.headers.get("authorization")))
        return httpx.Response(200, json={"path": request.url.path})

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            await asyncio.gather(
                client.get("/one", token="token-a"),
                client.get("/two", token="token-b"),
            )

    asyncio.run(_run())
    assert ("/one", "Bearer token-a") in seen
    assert ("/two", "Bearer token-b") in seen


def test_backend_client_does_not_persist_token_in_shared_headers() -> None:
    seen: list[str | None] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append(request.headers.get("authorization"))
        return httpx.Response(200, json={"ok": True})

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            await client.post(
                "/api/v1/cart/items",
                token="token-a",
                json={"dishId": "d1", "quantity": 1},
            )
            await client.post(
                "/api/v1/cart/items",
                token="token-b",
                json={"dishId": "d2", "quantity": 1},
            )
            # ensure default client headers do not contain user token
            assert "authorization" not in {k.lower() for k in client._require_client().headers}

    asyncio.run(_run())
    assert seen == ["Bearer token-a", "Bearer token-b"]


def test_backend_client_supports_methods() -> None:
    seen: list[tuple[str, str]] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append((request.method, str(request.url)))
        return httpx.Response(200, json={"ok": True})

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            await client.get("/a", token="t")
            await client.post("/b", token="t", json={"x": 1})
            await client.put("/c", token="t", json={"x": 2})
            await client.delete("/d", token="t")

    asyncio.run(_run())

    assert seen == [
        ("GET", "http://backend.test/a"),
        ("POST", "http://backend.test/b"),
        ("PUT", "http://backend.test/c"),
        ("DELETE", "http://backend.test/d"),
    ]


@pytest.mark.parametrize(
    ("status_code", "payload", "expected_type", "message"),
    [
        (400, {"message": "Bad input"}, BackendBadRequestError, "Bad input"),
        (401, {"message": "Unauthorized"}, BackendAuthenticationError, "Unauthorized"),
        (403, {"message": "Forbidden"}, BackendAuthorizationError, "Forbidden"),
        (404, {"message": "Missing"}, BackendNotFoundError, "Missing"),
        (409, {"message": "Conflict"}, BackendConflictError, "Conflict"),
        (422, {"message": "Invalid"}, BackendValidationError, "Invalid"),
        (429, {"message": "Slow down"}, BackendRateLimitError, "Slow down"),
    ],
)
def test_backend_client_maps_http_errors(
    status_code: int,
    payload: dict[str, object],
    expected_type: type[Exception],
    message: str,
) -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(status_code, json=payload)

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            with pytest.raises(expected_type, match=message):
                await client.get("/api/v1/test", token="token-a")

    asyncio.run(_run())


def test_backend_client_maps_5xx_to_unavailable_without_leaking_body() -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            500,
            json={"message": "SQL exploded", "stacktrace": "secret"},
        )

    async def _run() -> str:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            with pytest.raises(BackendUnavailableError) as exc_info:
                await client.get("/api/v1/test", token="token-a")
        return str(exc_info.value)

    message = asyncio.run(_run())
    assert "SQL exploded" not in message
    assert "secret" not in message
    assert "unavailable" in message.lower()


def test_backend_client_handles_non_json_error_response_safely() -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            502,
            text="<html>bad gateway</html>",
            headers={"content-type": "text/html"},
        )

    async def _run() -> str:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            with pytest.raises(BackendUnavailableError) as exc_info:
                await client.get("/api/v1/test", token="token-a")
        return str(exc_info.value)

    message = asyncio.run(_run())
    assert "bad gateway" not in message
    assert "<html>" not in message


def test_backend_client_maps_timeout() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ReadTimeout("timed out", request=request)

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=0.01,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            with pytest.raises(BackendTimeoutError, match="timed out"):
                await client.get("/api/v1/test", token="token-a")

    asyncio.run(_run())


def test_backend_client_maps_connection_error() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("boom", request=request)

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            with pytest.raises(BackendConnectionError, match="could not be reached"):
                await client.get("/api/v1/test", token="token-a")

    asyncio.run(_run())


def test_backend_client_no_automatic_retry_for_mutations() -> None:
    calls = 0

    def handler(_request: httpx.Request) -> httpx.Response:
        nonlocal calls
        calls += 1
        return httpx.Response(500, json={"message": "fail"})

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            with pytest.raises(BackendUnavailableError):
                await client.post(
                    "/api/v1/checkout/confirm",
                    token="token-a",
                    json={"confirm": True},
                )
            with pytest.raises(BackendUnavailableError):
                await client.put(
                    "/api/v1/cart/items/1",
                    token="token-a",
                    json={"quantity": 2},
                )
            with pytest.raises(BackendUnavailableError):
                await client.delete("/api/v1/cart/items/1", token="token-a")

    asyncio.run(_run())
    assert calls == 3


def test_backend_client_closes_underlying_client() -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json={"ok": True})

    async def _run() -> BackendApiClient:
        client = BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        )
        await client.start()
        assert client.is_started is True
        await client.close()
        return client

    client = asyncio.run(_run())
    assert client.is_started is False


def test_backend_client_add_cart_item_posts_to_verified_endpoint() -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["authorization"] = request.headers.get("authorization")
        seen["body"] = request.content.decode("utf-8")
        return httpx.Response(
            200,
            json={
                "success": True,
                "message": "Item added to cart successfully",
                "data": {"id": "11111111-1111-1111-1111-111111111111"},
            },
        )

    async def _run() -> object:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            return await client.add_cart_item(
                token="token-a",
                json={"dishId": "d1", "quantity": 2},
            )

    payload = asyncio.run(_run())

    assert seen["method"] == "POST"
    assert seen["path"] == "/api/v1/cart/items"
    assert seen["authorization"] == "Bearer token-a"
    assert '"dishId":"d1"' in str(seen["body"])
    assert '"quantity":2' in str(seen["body"])
    assert isinstance(payload, dict)
    assert payload["success"] is True


def test_backend_client_rejects_requests_when_not_started() -> None:
    client = BackendApiClient(
        base_url="http://backend.test",
        timeout_seconds=5.0,
        max_connections=10,
        max_keepalive_connections=5,
    )

    async def _run() -> None:
        with pytest.raises(RuntimeError, match="not started"):
            await client.get("/api/v1/cart", token="token-a")

    asyncio.run(_run())


def test_backend_client_handles_invalid_json_success_response() -> None:
    def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            200,
            content=b"not-json",
            headers={"content-type": "application/json"},
        )

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            with pytest.raises(BackendResponseError, match="invalid JSON"):
                await client.get("/api/v1/cart", token="token-a")

    asyncio.run(_run())


def test_backend_client_get_restaurant_dishes_hits_verified_endpoint() -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["params"] = dict(request.url.params)
        seen["authorization"] = request.headers.get("authorization")
        return httpx.Response(
            200,
            json={
                "success": True,
                "message": "ok",
                "data": {
                    "content": [],
                    "page": 0,
                    "size": 20,
                    "totalElements": 0,
                    "totalPages": 0,
                    "first": True,
                    "last": True,
                },
            },
        )

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            await client.get_restaurant_dishes(
                restaurant_id="r1",
                token="token-menu",
                params={"page": 0, "size": 20},
            )

    asyncio.run(_run())

    assert seen == {
        "method": "GET",
        "path": "/api/v1/restaurants/r1/dishes",
        "params": {"page": "0", "size": "20"},
        "authorization": "Bearer token-menu",
    }


def test_backend_client_get_cart_calls_verified_endpoint() -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["authorization"] = request.headers.get("authorization")
        return httpx.Response(200, json={"success": True, "message": "ok", "data": {}})

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            await client.get_cart(token="token-cart")

    asyncio.run(_run())

    assert seen == {
        "method": "GET",
        "path": "/api/v1/cart",
        "authorization": "Bearer token-cart",
    }


def test_backend_client_preview_checkout_calls_verified_endpoint() -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["method"] = request.method
        seen["path"] = request.url.path
        seen["authorization"] = request.headers.get("authorization")
        seen["body"] = request.content.decode("utf-8")
        return httpx.Response(200, json={"success": True, "message": "ok", "data": {}})

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=5.0,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            await client.preview_checkout(
                token="token-preview",
                json={"addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"},
            )

    asyncio.run(_run())

    assert seen["method"] == "POST"
    assert seen["path"] == "/api/v1/checkout/preview"
    assert seen["authorization"] == "Bearer token-preview"
    assert '"addressId":"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"' in str(seen["body"])


def test_backend_client_preview_checkout_does_not_retry_on_timeout() -> None:
    calls = 0

    def handler(request: httpx.Request) -> httpx.Response:
        nonlocal calls
        calls += 1
        raise httpx.ReadTimeout("timed out", request=request)

    async def _run() -> None:
        async with BackendApiClient(
            base_url="http://backend.test",
            timeout_seconds=0.01,
            max_connections=10,
            max_keepalive_connections=5,
            transport=httpx.MockTransport(handler),
        ) as client:
            with pytest.raises(BackendTimeoutError):
                await client.preview_checkout(
                    token="token-preview",
                    json={"addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"},
                )

    asyncio.run(_run())
    assert calls == 1
