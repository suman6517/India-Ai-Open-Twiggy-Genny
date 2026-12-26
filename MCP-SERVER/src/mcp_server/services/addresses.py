"""Application service for delivery address operations."""

from __future__ import annotations

from typing import Any

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.schemas.addresses import (
    AddressOutput,
    CreateAddressInput,
    CreateAddressOutput,
    DeleteAddressInput,
    DeleteAddressOutput,
    ListAddressesInput,
    ListAddressesOutput,
    SetDefaultAddressInput,
    SetDefaultAddressOutput,
    UpdateAddressInput,
    UpdateAddressOutput,
)
from mcp_server.services._response import unwrap_api_data


def _address_output_from_data(data: dict[str, Any]) -> AddressOutput:
    """Validate and normalize a backend address payload."""

    return AddressOutput.model_validate(data)


class AddressService:
    """Orchestrates address operations against the backend."""

    async def list_addresses(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: ListAddressesInput,
    ) -> ListAddressesOutput:
        """List the authenticated user's saved addresses."""

        del request
        payload = await client.list_addresses(token=token)
        data = unwrap_api_data(payload, context="list addresses")
        if not isinstance(data, list):
            raise TypeError("list addresses response data must be a list")

        addresses = [_address_output_from_data(item) for item in data if isinstance(item, dict)]
        if len(addresses) != len(data):
            # Preserve strictness if backend returns malformed entries.
            raise TypeError("list addresses response data must contain address objects")
        return ListAddressesOutput(addresses=addresses, totalAddresses=len(addresses))

    async def create_address(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: CreateAddressInput,
    ) -> CreateAddressOutput:
        """Create an address for the authenticated user.

        This is a non-idempotent mutation and must not be retried automatically.
        """

        payload = await client.create_address(token=token, json=request.to_request_body())
        data = unwrap_api_data(payload, context="create address")
        if not isinstance(data, dict):
            raise TypeError("create address response data must be an object")
        return CreateAddressOutput(address=_address_output_from_data(data))

    async def update_address(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: UpdateAddressInput,
    ) -> UpdateAddressOutput:
        """Update an existing address owned by the authenticated user.

        This is a non-idempotent mutation and must not be retried automatically.
        """

        payload = await client.update_address(
            address_id=str(request.addressId),
            token=token,
            json=request.to_request_body(),
        )
        data = unwrap_api_data(payload, context="update address")
        if not isinstance(data, dict):
            raise TypeError("update address response data must be an object")
        return UpdateAddressOutput(address=_address_output_from_data(data))

    async def set_default_address(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: SetDefaultAddressInput,
    ) -> SetDefaultAddressOutput:
        """Set an address as default for the authenticated user.

        This is a non-idempotent mutation and must not be retried automatically.
        """

        payload = await client.set_default_address(
            address_id=str(request.addressId),
            token=token,
        )
        data = unwrap_api_data(payload, context="set default address")
        if not isinstance(data, dict):
            raise TypeError("set default address response data must be an object")
        return SetDefaultAddressOutput(address=_address_output_from_data(data))

    async def delete_address(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: DeleteAddressInput,
    ) -> DeleteAddressOutput:
        """Delete/deactivate an address owned by the authenticated user.

        This is a non-idempotent mutation and must not be retried automatically.
        """

        await client.delete_address(address_id=str(request.addressId), token=token)
        return DeleteAddressOutput(addressId=request.addressId)
