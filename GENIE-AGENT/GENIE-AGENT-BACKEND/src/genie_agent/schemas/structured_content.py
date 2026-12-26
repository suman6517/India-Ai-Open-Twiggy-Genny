"""Structured chat content blocks (must match frontend contract exactly)."""

from __future__ import annotations

from typing import Annotated, Any, Literal

from pydantic import BaseModel, ConfigDict, Field


class RestaurantSummary(BaseModel):
    model_config = ConfigDict(extra="ignore")

    id: str
    name: str
    city: str | None = None
    cuisine: str | None = None
    rating: float | str | None = None
    priceBand: int | None = None
    isOpen: bool | None = None
    openHours: str | None = None
    openTime: str | None = None
    closeTime: str | None = None
    closesNextDay: bool | None = None
    description: str | None = None


class MenuDish(BaseModel):
    model_config = ConfigDict(extra="ignore")

    id: str
    name: str
    restaurantId: str | None = None
    restaurantName: str | None = None
    vegType: str | None = None
    jainFriendly: bool | None = None
    spiceLevel: int | None = None
    price: float | str | None = None
    prepMinutes: int | None = None
    rating: float | str | None = None
    isAvailable: bool | None = None
    allergens: list[str] | None = None
    allergensDeclared: bool | None = None


class CartItem(BaseModel):
    model_config = ConfigDict(extra="ignore")

    itemId: str | None = None
    dishId: str
    dishName: str
    quantity: int
    unitPrice: float | str | None = None
    subtotal: float | str | None = None


class CartRestaurantGroup(BaseModel):
    model_config = ConfigDict(extra="ignore")

    restaurantId: str
    restaurantName: str
    items: list[CartItem]
    restaurantSubtotal: float | str | None = None


class Cart(BaseModel):
    model_config = ConfigDict(extra="ignore")

    id: str | None = None
    status: str | None = None
    restaurantGroups: list[CartRestaurantGroup]
    subtotal: float | str | None = None
    totalItems: int | None = None
    totalRestaurants: int | None = None


class CheckoutPreviewItem(BaseModel):
    model_config = ConfigDict(extra="ignore")

    dishId: str
    dishName: str
    quantity: int
    unitPrice: float | str | None = None
    lineTotal: float | str | None = None


class CheckoutPreviewGroup(BaseModel):
    model_config = ConfigDict(extra="ignore")

    restaurantId: str
    restaurantName: str
    items: list[CheckoutPreviewItem]
    itemTotal: float | str | None = None
    deliveryFee: float | str | None = None
    taxes: float | str | None = None
    grandTotal: float | str | None = None


class CheckoutPreview(BaseModel):
    model_config = ConfigDict(extra="ignore")

    cartId: str | None = None
    addressId: str | None = None
    address: Address | None = None
    restaurantGroups: list[CheckoutPreviewGroup]
    itemTotal: float | str | None = None
    deliveryFee: float | str | None = None
    taxes: float | str | None = None
    grandTotal: float | str | None = None
    currency: str | None = None
    confirmationRequired: bool | None = None
    confirmationId: str | None = None
    confirmationExpiresAt: str | None = None


class OrderStatus(BaseModel):
    model_config = ConfigDict(extra="ignore")

    orderId: str
    status: str | None = None
    total: float | str | None = None
    currency: str | None = None
    createdAt: str | None = None
    items: list[dict[str, Any]] | None = None


class OrderStatusHistoryEntry(BaseModel):
    model_config = ConfigDict(extra="ignore")

    fromStatus: str | None = None
    toStatus: str
    actorType: str | None = None
    note: str | None = None
    changedAt: str | None = None


class OrderTracking(BaseModel):
    model_config = ConfigDict(extra="ignore")

    orderId: str
    status: str
    restaurantName: str | None = None
    statusHistory: list[OrderStatusHistoryEntry] | None = None


class Address(BaseModel):
    model_config = ConfigDict(extra="ignore")

    id: str
    label: str | None = None
    line1: str | None = None
    line2: str | None = None
    city: str | None = None
    state: str | None = None
    postalCode: str | None = None
    contactPhone: str | None = None
    isDefault: bool | None = None


class RestaurantsBlock(BaseModel):
    model_config = ConfigDict(extra="forbid")

    type: Literal["restaurants"] = "restaurants"
    restaurants: list[RestaurantSummary]


class RestaurantDetailsBlock(BaseModel):
    model_config = ConfigDict(extra="forbid")

    type: Literal["restaurant_details"] = "restaurant_details"
    restaurant: RestaurantSummary


class MenuBlock(BaseModel):
    model_config = ConfigDict(extra="forbid")

    type: Literal["menu"] = "menu"
    restaurantName: str | None = None
    dishes: list[MenuDish]


class CartBlock(BaseModel):
    model_config = ConfigDict(extra="forbid")

    type: Literal["cart"] = "cart"
    cart: Cart


class CheckoutPreviewBlock(BaseModel):
    model_config = ConfigDict(extra="forbid")

    type: Literal["checkout_preview"] = "checkout_preview"
    preview: CheckoutPreview


class OrderSummaryBlock(BaseModel):
    model_config = ConfigDict(extra="forbid")

    type: Literal["order_summary"] = "order_summary"
    order: OrderStatus


class OrderTrackingBlock(BaseModel):
    model_config = ConfigDict(extra="forbid")

    type: Literal["order_tracking"] = "order_tracking"
    tracking: OrderTracking


class AddressesBlock(BaseModel):
    model_config = ConfigDict(extra="forbid")

    type: Literal["addresses"] = "addresses"
    addresses: list[Address]


class AddressDetailsBlock(BaseModel):
    model_config = ConfigDict(extra="forbid")

    type: Literal["address_details"] = "address_details"
    address: Address
    deleted: bool | None = None


ChatStructuredBlock = Annotated[
    RestaurantsBlock
    | RestaurantDetailsBlock
    | MenuBlock
    | CartBlock
    | CheckoutPreviewBlock
    | OrderSummaryBlock
    | OrderTrackingBlock
    | AddressesBlock
    | AddressDetailsBlock,
    Field(discriminator="type"),
]
