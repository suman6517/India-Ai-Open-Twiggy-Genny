"""Application service for restaurant discovery tools."""

from __future__ import annotations

from typing import Any

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.schemas.restaurants import (
    GetRestaurantDetailsInput,
    GetRestaurantDetailsOutput,
    SearchRestaurantsInput,
    SearchRestaurantsOutput,
)
from mcp_server.services._response import unwrap_api_data


class RestaurantService:
    """Orchestrates restaurant search operations against the backend."""

    async def search_restaurants(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: SearchRestaurantsInput,
    ) -> SearchRestaurantsOutput:
        """Search restaurants using the verified backend endpoint."""

        payload = await client.get_restaurants(token=token, params=request.to_query_params())
        data = unwrap_api_data(payload, context="restaurant search")
        if not isinstance(data, dict):
            raise TypeError("restaurant search response data must be an object")

        # Normalize to the expected page shape before strict model validation.
        page_payload: dict[str, Any] = {
            "restaurants": data.get("content", []),
            "page": data.get("page"),
            "size": data.get("size"),
            "totalElements": data.get("totalElements"),
            "totalPages": data.get("totalPages"),
            "first": data.get("first"),
            "last": data.get("last"),
        }
        return SearchRestaurantsOutput.model_validate(page_payload)

    async def get_restaurant_details(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: GetRestaurantDetailsInput,
    ) -> GetRestaurantDetailsOutput:
        """Fetch restaurant details by ID using the verified backend endpoint."""

        payload = await client.get_restaurant_details(
            restaurant_id=request.restaurantId,
            token=token,
        )
        data = unwrap_api_data(payload, context="get restaurant details")
        if not isinstance(data, dict):
            raise TypeError("get restaurant details response data must be an object")

        return GetRestaurantDetailsOutput.model_validate({"restaurant": data})
