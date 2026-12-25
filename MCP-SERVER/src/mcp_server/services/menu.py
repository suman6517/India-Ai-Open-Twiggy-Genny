"""Application service for restaurant menu read operations."""

from __future__ import annotations

from typing import Any

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.schemas.menu import GetMenuInput, GetMenuOutput
from mcp_server.services._response import unwrap_api_data


class MenuService:
    """Orchestrates menu retrieval against the backend."""

    async def get_menu(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: GetMenuInput,
    ) -> GetMenuOutput:
        """Fetch a restaurant menu using the verified backend endpoint."""

        payload = await client.get_restaurant_dishes(
            restaurant_id=request.restaurantId,
            token=token,
            params=request.to_query_params(),
        )
        data = unwrap_api_data(payload, context="restaurant menu")
        if not isinstance(data, dict):
            raise TypeError("restaurant menu response data must be an object")

        page_payload: dict[str, Any] = {
            "restaurantId": request.restaurantId,
            "dishes": data.get("content", []),
            "page": data.get("page"),
            "size": data.get("size"),
            "totalElements": data.get("totalElements"),
            "totalPages": data.get("totalPages"),
            "first": data.get("first"),
            "last": data.get("last"),
        }
        return GetMenuOutput.model_validate(page_payload)
