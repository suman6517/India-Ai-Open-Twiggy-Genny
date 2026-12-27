"""Cart proxy routes (authenticated). Calls MCP/Spring; no LLM."""

from __future__ import annotations

from typing import Any

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field

from genie_agent.api import dependencies
from genie_agent.api.dependencies import get_current_session_id
from genie_agent.config.settings import get_settings
from genie_agent.mcp.client import MCPClient


router = APIRouter(prefix="/cart", tags=["cart"])


class UpdateQtyRequest(BaseModel):
    quantity: int = Field(ge=1, le=99)


def _get_auth_service(request: Request):
    return dependencies.get_auth_service(request)


def _cart_from_result(result: Any) -> dict[str, Any]:
    sc = result.structured_content if isinstance(getattr(result, "structured_content", None), dict) else {}
    data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
    if isinstance(data, dict):
        return data
    return {"raw": sc}


async def _call(name: str, args: dict[str, Any], request: Request, session_id: str) -> dict[str, Any]:
    auth = _get_auth_service(request)
    token = await auth.get_access_token(session_id)
    if not token:
        raise HTTPException(status_code=401, detail="Session expired or invalid")
    client = MCPClient(get_settings())
    try:
        result = await client.call_tool(name=name, arguments=args, auth_token=token)
    except Exception as exc:
        # try one refresh on auth failure
        msg = str(exc).lower()
        if "unauthorized" in msg or "401" in msg:
            new_token = await auth.handle_mcp_auth_failure(session_id)
            if new_token:
                result = await client.call_tool(name=name, arguments=args, auth_token=new_token)
            else:
                raise HTTPException(status_code=401, detail="Session expired or invalid") from exc
        else:
            raise HTTPException(status_code=400, detail=str(exc)) from exc
    if result.is_error:
        # return real backend error
        err = result.structured_content or {"message": "Cart operation failed"}
        raise HTTPException(status_code=400, detail=err)
    return _cart_from_result(result)


@router.get("")
async def get_cart(request: Request, session_id: str = Depends(get_current_session_id)) -> dict[str, Any]:
    return await _call("view_cart", {}, request, session_id)


@router.patch("/items/{item_id}")
async def update_cart_item(item_id: str, payload: UpdateQtyRequest, request: Request, session_id: str = Depends(get_current_session_id)) -> dict[str, Any]:
    data = await _call("update_cart_item", {"itemId": item_id, "quantity": payload.quantity}, request, session_id)
    # always return fresh cart from backend
    return await _call("view_cart", {}, request, session_id)


@router.delete("/items/{item_id}")
async def remove_cart_item(item_id: str, request: Request, session_id: str = Depends(get_current_session_id)) -> dict[str, Any]:
    await _call("remove_cart_item", {"itemId": item_id}, request, session_id)
    return await _call("view_cart", {}, request, session_id)
