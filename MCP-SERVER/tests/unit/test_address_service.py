from __future__ import annotations

import asyncio

import pytest

from mcp_server.clients.errors import BackendResponseError
from mcp_server.schemas.addresses import (
    CreateAddressInput,
    ListAddressesInput,
    SetDefaultAddressInput,
    UpdateAddressInput,
)
from mcp_server.services.addresses import AddressService


class _FakeAddressClient:
    def __init__(self, response: object = None) -> None:
        self.response = response
        self.calls: list[dict[str, object]] = []

    async def list_addresses(self, *, token: str) -> object:
        self.calls.append({"op": "list", "token": token})
        return self.response

    async def create_address(self, *, token: str, json: dict[str, object]) -> object:
        self.calls.append({"op": "create", "token": token, "json": json})
        return self.response

    async def update_address(
        self, *, address_id: str, token: str, json: dict[str, object]
    ) -> object:
        self.calls.append({"op": "update", "address_id": address_id, "token": token, "json": json})
        return self.response

    async def set_default_address(self, *, address_id: str, token: str) -> object:
        self.calls.append({"op": "set_default", "address_id": address_id, "token": token})
        return self.response


def _addr() -> dict[str, object]:
    return {
        "id": "11111111-1111-1111-1111-111111111111",
        "label": "HOME",
        "line1": "12 Main St",
        "line2": None,
        "city": "Bengaluru",
        "state": "KA",
        "postalCode": "560001",
        "lat": 12.971,
        "lng": 77.594,
        "contactPhone": "+919999999999",
        "isDefault": True,
    }


def test_list_addresses_returns_typed_output() -> None:
    client = _FakeAddressClient(response={"success": True, "message": "ok", "data": [_addr()]})
    service = AddressService()
    result = asyncio.run(
        service.list_addresses(client=client, token="t", request=ListAddressesInput())
    )  # type: ignore[arg-type]
    assert client.calls == [{"op": "list", "token": "t"}]
    assert result.totalAddresses == 1
    assert result.addresses[0].city == "Bengaluru"
    assert result.addresses[0].isDefault is True


def test_list_addresses_rejects_bad_shape() -> None:
    client = _FakeAddressClient(response={"success": True, "message": "ok", "data": {}})
    service = AddressService()
    with pytest.raises(TypeError):
        asyncio.run(service.list_addresses(client=client, token="t", request=ListAddressesInput()))  # type: ignore[arg-type]


def test_create_address_passes_body_and_returns_id() -> None:
    client = _FakeAddressClient(response={"success": True, "message": "ok", "data": _addr()})
    service = AddressService()
    req = CreateAddressInput(line1="12 Main St", city="Bengaluru", label="HOME", isDefault=False)
    result = asyncio.run(service.create_address(client=client, token="t", request=req))  # type: ignore[arg-type]
    assert client.calls[0]["op"] == "create"
    assert client.calls[0]["json"]["isDefault"] is False
    assert result.created is True
    assert str(result.address.id) == _addr()["id"]


def test_update_address_uses_path_id_and_body() -> None:
    client = _FakeAddressClient(response={"success": True, "message": "ok", "data": _addr()})
    service = AddressService()
    req = UpdateAddressInput(
        addressId="11111111-1111-1111-1111-111111111111", line1="New", city="Bengaluru"
    )
    result = asyncio.run(service.update_address(client=client, token="t", request=req))  # type: ignore[arg-type]
    assert client.calls[0]["op"] == "update"
    assert client.calls[0]["address_id"] == "11111111-1111-1111-1111-111111111111"
    assert client.calls[0]["json"]["line1"] == "New"
    assert result.updated is True


def test_set_default_address_calls_patch_endpoint() -> None:
    client = _FakeAddressClient(response={"success": True, "message": "ok", "data": _addr()})
    service = AddressService()
    req = SetDefaultAddressInput(addressId="11111111-1111-1111-1111-111111111111")
    result = asyncio.run(service.set_default_address(client=client, token="t", request=req))  # type: ignore[arg-type]
    assert client.calls == [
        {"op": "set_default", "address_id": "11111111-1111-1111-1111-111111111111", "token": "t"}
    ]
    assert result.defaultUpdated is True


def test_create_address_rejects_bad_envelope() -> None:
    client = _FakeAddressClient(response={"nope": True})
    service = AddressService()
    req = CreateAddressInput(line1="12 Main St", city="Bengaluru")
    with pytest.raises(BackendResponseError):
        asyncio.run(service.create_address(client=client, token="t", request=req))  # type: ignore[arg-type]
