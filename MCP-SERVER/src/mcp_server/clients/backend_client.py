"""Asynchronous HTTP client for the Twiggy Genie Spring Boot backend."""

from __future__ import annotations

import logging
from collections.abc import Mapping
from typing import Any

import httpx

from mcp_server.clients.errors import (
    BackendConnectionError,
    BackendResponseError,
    BackendTimeoutError,
    backend_error_from_response,
)

logger = logging.getLogger(__name__)


class BackendApiClient:
    """Managed HTTPX client for verified backend API calls.

    The client reuses a single ``httpx.AsyncClient``. Authentication is provided
    per request and is never stored as mutable shared client state.
    """

    def __init__(
        self,
        *,
        base_url: str,
        timeout_seconds: float,
        max_connections: int,
        max_keepalive_connections: int,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        self._base_url = base_url.rstrip("/")
        self._timeout = httpx.Timeout(timeout_seconds)
        self._limits = httpx.Limits(
            max_connections=max_connections,
            max_keepalive_connections=max_keepalive_connections,
        )
        self._transport = transport
        self._client: httpx.AsyncClient | None = None

    @property
    def is_started(self) -> bool:
        """Whether the underlying HTTPX client is initialized."""

        return self._client is not None

    async def start(self) -> None:
        """Initialize the underlying HTTPX client."""

        if self._client is not None:
            return
        self._client = httpx.AsyncClient(
            base_url=self._base_url,
            timeout=self._timeout,
            limits=self._limits,
            transport=self._transport,
            headers={"Accept": "application/json"},
            follow_redirects=False,
        )

    async def close(self) -> None:
        """Close the underlying HTTPX client."""

        if self._client is None:
            return
        client = self._client
        self._client = None
        await client.aclose()

    async def __aenter__(self) -> BackendApiClient:
        await self.start()
        return self

    async def __aexit__(self, exc_type: object, exc: object, tb: object) -> None:
        await self.close()

    def _require_client(self) -> httpx.AsyncClient:
        if self._client is None:
            raise RuntimeError("BackendApiClient is not started")
        return self._client

    async def request(
        self,
        method: str,
        path: str,
        *,
        token: str,
        params: Mapping[str, Any] | None = None,
        json: Any = None,
    ) -> Any:
        """Make an authenticated backend request.

        The bearer token is sent only on this request's headers.
        """

        client = self._require_client()
        headers = {"Authorization": f"Bearer {token}"}
        normalized_path = path if path.startswith("/") else f"/{path}"

        try:
            response = await client.request(
                method=method.upper(),
                url=normalized_path,
                params=params,
                json=json,
                headers=headers,
            )
        except httpx.TimeoutException as exc:
            raise BackendTimeoutError(
                message="The backend request timed out.",
            ) from exc
        except httpx.RequestError as exc:
            raise BackendConnectionError(
                message="The backend service could not be reached.",
            ) from exc

        return self._handle_response(response)

    async def get(
        self,
        path: str,
        *,
        token: str,
        params: Mapping[str, Any] | None = None,
    ) -> Any:
        """Send an authenticated GET request."""

        return await self.request("GET", path, token=token, params=params)

    async def post(self, path: str, *, token: str, json: Any = None) -> Any:
        """Send an authenticated POST request."""

        return await self.request("POST", path, token=token, json=json)

    async def put(self, path: str, *, token: str, json: Any = None) -> Any:
        """Send an authenticated PUT request."""

        return await self.request("PUT", path, token=token, json=json)

    async def delete(self, path: str, *, token: str, json: Any = None) -> Any:
        """Send an authenticated DELETE request."""

        return await self.request("DELETE", path, token=token, json=json)

    async def get_restaurants(
        self,
        *,
        token: str,
        params: Mapping[str, Any] | None = None,
    ) -> Any:
        """Fetch restaurants from the verified backend endpoint."""

        return await self.get("/api/v1/restaurants", token=token, params=params)

    async def get_restaurant_dishes(
        self,
        *,
        restaurant_id: str,
        token: str,
        params: Mapping[str, Any] | None = None,
    ) -> Any:
        """Fetch dishes for a restaurant from the verified backend endpoint."""

        return await self.get(
            f"/api/v1/restaurants/{restaurant_id}/dishes",
            token=token,
            params=params,
        )

    async def add_cart_item(
        self,
        *,
        token: str,
        json: Mapping[str, Any],
    ) -> Any:
        """Add an item to the authenticated user's cart.

        This calls a non-idempotent mutation endpoint. Callers must not retry
        automatically on ambiguous failures.
        """

        return await self.post("/api/v1/cart/items", token=token, json=json)

    async def get_cart(self, *, token: str) -> Any:
        """Fetch the authenticated user's cart.

        The backend returns the active cart or an empty cart response when none
        exists. No automatic retry is performed.
        """

        return await self.get("/api/v1/cart", token=token)

    async def preview_checkout(
        self,
        *,
        token: str,
        json: Mapping[str, Any],
    ) -> Any:
        """Preview checkout for the authenticated user's active cart.

        This is a POST endpoint that creates a time-limited confirmation record
        on the backend. Callers must not retry automatically on ambiguous
        failures.
        """

        return await self.post("/api/v1/checkout/preview", token=token, json=json)

    async def confirm_checkout(
        self,
        *,
        token: str,
        json: Mapping[str, Any],
    ) -> Any:
        """Confirm checkout and place an order.

        This is a non-idempotent mutation endpoint. Callers must not retry
        automatically on ambiguous failures.
        """

        return await self.post("/api/v1/checkout/confirm", token=token, json=json)

    async def get_order_tracking(self, *, order_id: str, token: str) -> Any:
        """Fetch order tracking details for an authenticated user."""

        return await self.get(f"/api/v1/orders/{order_id}/tracking", token=token)

    async def cancel_order(
        self,
        *,
        order_id: str,
        token: str,
        json: Mapping[str, Any],
    ) -> Any:
        """Cancel an order for the authenticated user.

        This is a non-idempotent mutation endpoint. Callers must not retry
        automatically on ambiguous failures.
        """

        return await self.post(f"/api/v1/orders/{order_id}/cancel", token=token, json=json)

    def _handle_response(self, response: httpx.Response) -> Any:
        payload = self._parse_payload(response)

        if response.is_success:
            return payload

        raise backend_error_from_response(
            status_code=response.status_code,
            payload=payload,
        )

    def _parse_payload(self, response: httpx.Response) -> Any:
        if response.status_code == 204 or not response.content:
            return None

        content_type = response.headers.get("content-type", "").lower()
        looks_like_json = "json" in content_type or "+json" in content_type
        if looks_like_json:
            try:
                return response.json()
            except ValueError as exc:
                raise BackendResponseError(
                    message="The backend returned an invalid JSON response.",
                    status_code=response.status_code,
                ) from exc

        # For non-JSON responses, avoid exposing raw backend bodies.
        # If it was a success, return a minimal safe marker; callers should expect JSON.
        if response.is_success:
            logger.warning(
                "backend_non_json_success_response",
                extra={"status_code": response.status_code, "content_type": content_type},
            )
            return {"content_type": content_type, "content": None}

        # Error response with non-JSON body: map using status code only.
        return None
