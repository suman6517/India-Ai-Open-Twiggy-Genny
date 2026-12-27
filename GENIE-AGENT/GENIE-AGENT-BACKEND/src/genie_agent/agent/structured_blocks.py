"""Map trusted MCP tool results to validated frontend structured blocks."""

from __future__ import annotations

from typing import Any

from pydantic import TypeAdapter, ValidationError

from genie_agent.schemas.structured_content import (
    Address,
    Cart,
    ChatStructuredBlock,
    CheckoutPreview,
    MenuDish,
    OrderStatus,
    OrderTracking,
    RestaurantSummary,
)

_BLOCK_ADAPTER: TypeAdapter[ChatStructuredBlock] = TypeAdapter(ChatStructuredBlock)

# Tools whose structured output may be mapped. Unknown tools are ignored.
_ALLOWED_TOOLS = {
    "search_restaurants",
    "get_restaurant_details",
    "get_menu",
    "view_cart",
    "add_to_cart",
    "preview_order",
    "place_order",
    "get_order_details",
    "track_order",
    "list_orders",
    "cancel_order",
    "list_addresses",
    "create_address",
    "update_address",
    "set_default_address",
    "delete_address",
}

_MUTATION_TOOLS = {
    "add_to_cart",
    "preview_order",
    "place_order",
    "cancel_order",
    "update_preferences",
    "update_allergy_profile",
    "create_address",
    "update_address",
    "set_default_address",
    "delete_address",
}


def map_tool_results_to_structured_blocks(
    tool_results: list[dict[str, Any]],
) -> list[dict[str, Any]]:
    """Return validated structured blocks from tool results.

    - Allowlisted tool names only.
    - Successful/validated results only for mutation-derived cards.
    - Preserves relevant blocks across multiple tool calls.
    - Drops malformed/unknown shapes safely.
    """
    blocks: list[dict[str, Any]] = []
    seen: set[str] = set()

    for result in tool_results:
        if not isinstance(result, dict):
            continue
        name = str(result.get("name") or "")
        if name not in _ALLOWED_TOOLS:
            continue
        if bool(result.get("blocked")) or bool(result.get("is_error")):
            continue
        sc = result.get("structured_content")
        if not isinstance(sc, dict):
            continue

        for block in _blocks_for_tool(name, sc):
            try:
                validated = _BLOCK_ADAPTER.validate_python(block)
                dumped = validated.model_dump(mode="json", exclude_none=True)
            except ValidationError:
                continue
            key = _block_key(dumped)
            if key in seen:
                # keep latest version for same entity block (replace earlier)
                blocks = [b for b in blocks if _block_key(b) != key]
            seen.add(key)
            blocks.append(dumped)

    return blocks


def _blocks_for_tool(name: str, sc: dict[str, Any]) -> list[dict[str, Any]]:
    if name == "search_restaurants":
        return _restaurants_blocks(sc)
    if name == "get_restaurant_details":
        return _restaurant_details_blocks(sc)
    if name == "get_menu":
        return _menu_blocks(sc)
    if name in {"view_cart", "add_to_cart"}:
        return _cart_blocks(sc)
    if name == "preview_order":
        return _preview_blocks(sc)
    if name in {"place_order", "get_order_details", "cancel_order"}:
        return _order_summary_blocks(sc)
    if name == "track_order":
        return _tracking_blocks(sc)
    if name == "list_orders":
        return _orders_list_blocks(sc)
    if name == "list_addresses":
        return _addresses_blocks(sc)
    if name in {"create_address", "update_address", "set_default_address", "delete_address"}:
        return _address_mutation_blocks(name, sc)
    return []


def _data(sc: dict[str, Any]) -> dict[str, Any]:
    data = sc.get("data")
    return data if isinstance(data, dict) else sc


def _restaurants_blocks(sc: dict[str, Any]) -> list[dict[str, Any]]:
    items = sc.get("restaurants")
    if not isinstance(items, list):
        data = _data(sc)
        items = data.get("restaurants") or data.get("items") or data.get("content")
    if not isinstance(items, list):
        return []
    restaurants: list[dict[str, Any]] = []
    for item in items:
        if not isinstance(item, dict):
            continue
        try:
            restaurants.append(
                RestaurantSummary.model_validate(item).model_dump(mode="json", exclude_none=True)
            )
        except ValidationError:
            continue
    if not restaurants:
        return []
    return [{"type": "restaurants", "restaurants": restaurants}]


def _restaurant_details_blocks(sc: dict[str, Any]) -> list[dict[str, Any]]:
    restaurant = sc.get("restaurant")
    if not isinstance(restaurant, dict):
        data = _data(sc)
        restaurant = data.get("restaurant") if isinstance(data.get("restaurant"), dict) else data
    if not isinstance(restaurant, dict):
        return []
    try:
        r = RestaurantSummary.model_validate(restaurant).model_dump(mode="json", exclude_none=True)
    except ValidationError:
        return []
    return [{"type": "restaurant_details", "restaurant": r}]


def _menu_blocks(sc: dict[str, Any]) -> list[dict[str, Any]]:
    source = _data(sc)
    dishes = source.get("dishes")
    if not isinstance(dishes, list):
        dishes = source.get("items") if isinstance(source.get("items"), list) else None
    if not isinstance(dishes, list):
        return []
    valid: list[dict[str, Any]] = []
    restaurant_name: str | None = None
    for item in dishes:
        if not isinstance(item, dict):
            continue
        try:
            dish = MenuDish.model_validate(item).model_dump(mode="json", exclude_none=True)
        except ValidationError:
            continue
        valid.append(dish)
        if not restaurant_name and isinstance(dish.get("restaurantName"), str):
            restaurant_name = dish["restaurantName"]
    if not valid:
        return []
    block: dict[str, Any] = {"type": "menu", "dishes": valid}
    if restaurant_name:
        block["restaurantName"] = restaurant_name
    return [block]


def _cart_blocks(sc: dict[str, Any]) -> list[dict[str, Any]]:
    cart = _data(sc)
    if not isinstance(cart, dict) or not isinstance(cart.get("restaurantGroups"), list):
        return []
    try:
        c = Cart.model_validate(cart).model_dump(mode="json", exclude_none=True)
    except ValidationError:
        return []
    return [{"type": "cart", "cart": c}]


def _preview_blocks(sc: dict[str, Any]) -> list[dict[str, Any]]:
    preview = _data(sc)
    if not isinstance(preview, dict) or not isinstance(preview.get("restaurantGroups"), list):
        return []
    if preview.get("confirmationId") is None and preview.get("grandTotal") is None:
        return []
    try:
        p = CheckoutPreview.model_validate(preview).model_dump(mode="json", exclude_none=True)
    except ValidationError:
        return []
    return [{"type": "checkout_preview", "preview": p}]


def _order_summary_blocks(sc: dict[str, Any]) -> list[dict[str, Any]]:
    data = _data(sc)
    if not isinstance(data, dict):
        return []
    # handle nested shapes: {order:{...}} or {data:{order:{...}}}
    order = data
    if not (data.get("orderId") or data.get("id")):
        if isinstance(data.get("order"), dict):
            order = data["order"]
        elif isinstance(data.get("orderDetails"), dict):
            order = data["orderDetails"]
    if not isinstance(order, dict):
        return []
    order_id = order.get("orderId") or order.get("id")
    if not isinstance(order_id, str) or not order_id:
        # maybe the order is one level deeper (e.g. list_orders single result shape)
        return []
    normalized = dict(order)
    normalized["orderId"] = order_id
    if "total" not in normalized and normalized.get("grandTotal") is not None:
        normalized["total"] = normalized.get("grandTotal")
    try:
        o = OrderStatus.model_validate(normalized).model_dump(mode="json", exclude_none=True)
    except ValidationError:
        # minimal fallback for partial payloads
        o = {"orderId": order_id}
        for k in ("status", "restaurantName", "createdAt", "paymentStatus"):
            if normalized.get(k) is not None:
                o[k] = normalized.get(k)
        if normalized.get("total") is not None:
            o["total"] = normalized.get("total")
        elif normalized.get("grandTotal") is not None:
            o["total"] = normalized.get("grandTotal")
    return [{"type": "order_summary", "order": o}]


def _tracking_blocks(sc: dict[str, Any]) -> list[dict[str, Any]]:
    tracking = _data(sc)
    if not isinstance(tracking, dict):
        return []
    try:
        tr = OrderTracking.model_validate(tracking).model_dump(mode="json", exclude_none=True)
    except ValidationError:
        return []
    return [{"type": "order_tracking", "tracking": tr}]


def _orders_list_blocks(sc: dict[str, Any]) -> list[dict[str, Any]]:
    data = _data(sc)
    # MCP list_orders returns checkout-grouped history: {checkouts:[{orders:[...]}], ...}
    raw_orders: list[dict[str, Any]] = []
    checkouts = data.get("checkouts") if isinstance(data, dict) else None
    if isinstance(checkouts, list):
        for g in checkouts:
            if not isinstance(g, dict):
                continue
            group_orders = g.get("orders")
            if isinstance(group_orders, list):
                for o in group_orders:
                    if isinstance(o, dict):
                        merged = dict(o)
                        # carry group context when missing
                        if merged.get("grandTotal") is None and g.get("grandTotal") is not None:
                            merged["grandTotal"] = g.get("grandTotal")
                        if not merged.get("createdAt") and g.get("createdAt"):
                            merged["createdAt"] = g.get("createdAt")
                        if not merged.get("checkoutId") and g.get("checkoutId"):
                            merged["checkoutId"] = g.get("checkoutId")
                        raw_orders.append(merged)
    if not raw_orders:
        items = data.get("orders") if isinstance(data, dict) else None
        if not isinstance(items, list):
            items = sc.get("orders") if isinstance(sc.get("orders"), list) else None
        if isinstance(items, list):
            raw_orders = [o for o in items if isinstance(o, dict)]
    if not raw_orders:
        # maybe single order object
        if isinstance(data, dict) and (data.get("orderId") or data.get("id")):
            raw_orders = [data]
        else:
            return []
    blocks: list[dict[str, Any]] = []
    for o in raw_orders:
        order = dict(o)
        oid = order.get("orderId") or order.get("id")
        if not isinstance(oid, str) or not oid:
            continue
        order["orderId"] = oid
        # normalize common fields
        if "total" not in order and order.get("grandTotal") is not None:
            order["total"] = order.get("grandTotal")
        if "restaurantName" not in order and order.get("restaurantName") is None:
            pass
        try:
            normalized = OrderStatus.model_validate(order).model_dump(mode="json", exclude_none=True)
        except ValidationError:
            # minimal fallback
            normalized = {"orderId": oid}
            for k in ("status", "restaurantName", "createdAt"):
                if order.get(k) is not None:
                    normalized[k] = order.get(k)
            if order.get("total") is not None:
                normalized["total"] = order["total"]
            if order.get("itemCount") is not None:
                normalized["itemCount"] = order["itemCount"]
        blocks.append({"type": "order_summary", "order": normalized})
    return blocks


def _addresses_blocks(sc: dict[str, Any]) -> list[dict[str, Any]]:
    items = sc.get("addresses")
    if not isinstance(items, list):
        data = _data(sc)
        items = data.get("addresses") if isinstance(data, dict) else None
    if not isinstance(items, list):
        return []
    addresses: list[dict[str, Any]] = []
    for item in items:
        if not isinstance(item, dict):
            continue
        try:
            addresses.append(
                Address.model_validate(item).model_dump(mode="json", exclude_none=True)
            )
        except ValidationError:
            continue
    # Successful list_addresses may legitimately be empty; emit an empty block so
    # the frontend can render its empty state. If items existed but none validated,
    # suppress to avoid masking malformed data as "no addresses".
    if not addresses and len(items) > 0:
        return []
    return [{"type": "addresses", "addresses": addresses}]


def _address_mutation_blocks(name: str, sc: dict[str, Any]) -> list[dict[str, Any]]:
    # delete returns {addressId, deleted,...} with no full address.
    if name == "delete_address":
        addr_id = sc.get("addressId")
        if not isinstance(addr_id, str) or not addr_id:
            data = _data(sc)
            addr_id = data.get("addressId") if isinstance(data, dict) else None
        if not isinstance(addr_id, str) or not addr_id:
            return []
        block: dict[str, Any] = {
            "type": "address_details",
            "address": {"id": addr_id},
            "deleted": True,
        }
        try:
            validated = _BLOCK_ADAPTER.validate_python(block)
            return [validated.model_dump(mode="json", exclude_none=True)]
        except ValidationError:
            return []
    # create/update/set_default return {address:{...}, ...}
    addr = sc.get("address")
    if not isinstance(addr, dict):
        data = _data(sc)
        addr = data.get("address") if isinstance(data, dict) else None
    if not isinstance(addr, dict):
        return []
    try:
        a = Address.model_validate(addr).model_dump(mode="json", exclude_none=True)
    except ValidationError:
        return []
    return [{"type": "address_details", "address": a}]


def _block_key(block: dict[str, Any]) -> str:
    btype = str(block.get("type") or "")
    if btype == "restaurants":
        ids = [str(r.get("id")) for r in block.get("restaurants", []) if isinstance(r, dict)]
        return "restaurants:" + ",".join(ids[:20])
    if btype == "restaurant_details":
        r = block.get("restaurant") or {}
        return f"restaurant_details:{r.get('id')}"
    if btype == "menu":
        dishes = block.get("dishes") or []
        first = dishes[0].get("restaurantId") if dishes and isinstance(dishes[0], dict) else None
        return f"menu:{first or block.get('restaurantName') or 'unknown'}"
    if btype == "cart":
        cart = block.get("cart") or {}
        return f"cart:{cart.get('id') or 'current'}"
    if btype == "checkout_preview":
        p = block.get("preview") or {}
        return f"checkout_preview:{p.get('confirmationId') or p.get('cartId') or 'current'}"
    if btype == "order_summary":
        o = block.get("order") or {}
        return f"order_summary:{o.get('orderId')}"
    if btype == "order_tracking":
        t = block.get("tracking") or {}
        return f"order_tracking:{t.get('orderId')}"
    if btype == "addresses":
        ids = [str(a.get("id")) for a in block.get("addresses", []) if isinstance(a, dict)]
        return "addresses:" + ",".join(ids[:20])
    if btype == "address_details":
        a = block.get("address") or {}
        return f"address_details:{a.get('id')}"
    return btype
