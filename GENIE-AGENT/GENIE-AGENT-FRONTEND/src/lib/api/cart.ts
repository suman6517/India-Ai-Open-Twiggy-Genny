import { apiRequest } from "@/lib/api/client";

export type UpdateCartQtyResponse = unknown;

export function getCart(token: string): Promise<unknown> {
  return apiRequest("/api/v1/cart", { method: "GET", token });
}

export function updateCartItemQuantity(token: string, itemId: string, quantity: number): Promise<unknown> {
  return apiRequest(`/api/v1/cart/items/${encodeURIComponent(itemId)}`, {
    method: "PATCH",
    token,
    body: { quantity },
  });
}

export function removeCartItem(token: string, itemId: string): Promise<unknown> {
  return apiRequest(`/api/v1/cart/items/${encodeURIComponent(itemId)}`, {
    method: "DELETE",
    token,
  });
}
