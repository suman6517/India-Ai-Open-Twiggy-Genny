import { useEffect, useState } from "react";
import { Minus, Plus, ShoppingBag, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { updateCartItemQuantity, removeCartItem } from "@/lib/api/cart";
import type { Cart } from "@/lib/types/food";

function money(value?: number | string | null): string | null {
  if (value === null || value === undefined || value === "") return null;
  const n = typeof value === "string" ? Number(value) : value;
  return Number.isFinite(n) ? `₹${n}` : String(value);
}

function normalizeCart(raw: any): Cart | null {
  if (!raw || typeof raw !== "object") return null;
  // backend/MCP may return {items,subtotal,...} or {restaurantGroups,...}
  if (Array.isArray(raw.restaurantGroups)) return raw as Cart;
  if (Array.isArray(raw.items)) {
    // flat items shape from Spring/MCP
    const groupsMap = new Map<string, any>();
    for (const it of raw.items) {
      const rid = String(it.restaurantId ?? "unknown");
      const rname = String(it.restaurantName ?? "Restaurant");
      if (!groupsMap.has(rid)) groupsMap.set(rid, { restaurantId: rid, restaurantName: rname, items: [] });
      groupsMap.get(rid).items.push({
        itemId: it.id ?? it.itemId ?? it.cartItemId,
        dishId: it.dishId ?? it.dish?.id,
        dishName: it.dishName ?? it.name ?? it.dish?.name ?? "Item",
        quantity: Number(it.quantity ?? 1),
        unitPrice: it.unitPrice ?? it.price,
        subtotal: it.subtotal ?? it.lineTotal,
      });
    }
    const restaurantGroups = Array.from(groupsMap.values());
    const totalItems = restaurantGroups.reduce((n, g) => n + g.items.reduce((m: number, i: any) => m + (i.quantity || 0), 0), 0);
    return { restaurantGroups, subtotal: raw.subtotal ?? raw.total, totalItems };
  }
  return null;
}

type Props = {
  cart: Cart;
  onComposeInstruction?: (instruction: string) => void;
  onSubmitInstruction?: (instruction: string) => void;
  token?: string | null;
  disabled?: boolean;
};

export function CartSummary({ cart, token, disabled }: Props) {
  const [localCart, setLocalCart] = useState<Cart>(cart);
  const [busyItemId, setBusyItemId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => { setLocalCart(cart); }, [cart]);

  const groups = localCart.restaurantGroups ?? [];
  const isEmpty = groups.length === 0 || (localCart.totalItems ?? 0) === 0;

  async function setQty(itemId: string | undefined, quantity: number) {
    if (!token || !itemId) { setError("Missing cart item id or session."); return; }
    if (quantity < 1 || quantity > 99) { setError("Quantity must be between 1 and 99."); return; }
    setBusyItemId(itemId);
    setError(null);
    try {
      const res = await updateCartItemQuantity(token, itemId, quantity);
      const normalized = normalizeCart(res);
      if (normalized) setLocalCart(normalized);
    } catch (e: any) {
      setError(e?.message || "Failed to update cart quantity.");
    } finally {
      setBusyItemId(null);
    }
  }

  async function remove(itemId: string | undefined) {
    if (!token || !itemId) { setError("Missing cart item id or session."); return; }
    setBusyItemId(itemId);
    setError(null);
    try {
      const res = await removeCartItem(token, itemId);
      const normalized = normalizeCart(res);
      if (normalized) setLocalCart(normalized);
    } catch (e: any) {
      setError(e?.message || "Failed to remove cart item.");
    } finally {
      setBusyItemId(null);
    }
  }

  return (
    <Card className="border-border/70 bg-white/85 backdrop-blur-sm">
      <CardHeader className="pb-3">
        <CardTitle className="flex items-center gap-2 text-base">
          <span className="flex size-8 items-center justify-center rounded-lg bg-[#F3ECFF] text-[#7C3AED]"><ShoppingBag className="size-4" /></span>
          Your cart
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {error && <div className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">{error}</div>}
        {isEmpty ? (
          <div className="rounded-xl border border-dashed border-border bg-secondary/30 px-4 py-6 text-center text-sm text-muted-foreground">
            Your cart is empty. Ask Genie to add a dish when you’re ready.
          </div>
        ) : (
          groups.map((group) => (
            <div key={group.restaurantId} className="rounded-xl border border-border/70 bg-[#FCFAFF] p-3">
              <p className="text-sm font-medium text-foreground">{group.restaurantName}</p>
              <div className="mt-2 space-y-2">
                {group.items.map((item) => {
                  const itemId = item.itemId;
                  const busy = busyItemId === itemId;
                  return (
                    <div key={itemId ?? `${item.dishId}-${item.dishName}`} className="flex items-start justify-between gap-3 text-sm">
                      <div className="min-w-0 flex-1">
                        <p className="text-foreground">{item.dishName}</p>
                        <p className="text-xs text-muted-foreground">{money(item.unitPrice) ? `${money(item.unitPrice)} each` : ""}</p>
                        <div className="mt-1.5 flex flex-wrap items-center gap-1.5" onClick={(e) => e.stopPropagation()}>
                          <Button type="button" size="icon-sm" variant="outline" disabled={disabled || busy || !itemId || item.quantity <= 1} aria-label={`Decrease ${item.dishName}`} onClick={(e) => { e.preventDefault(); e.stopPropagation(); void setQty(itemId, item.quantity - 1); }}><Minus className="size-3" /></Button>
                          <span className="min-w-8 text-center text-xs text-muted-foreground" aria-label={`Quantity ${item.quantity}`}>{item.quantity}</span>
                          <Button type="button" size="icon-sm" variant="outline" disabled={disabled || busy || !itemId} aria-label={`Increase ${item.dishName}`} onClick={(e) => { e.preventDefault(); e.stopPropagation(); void setQty(itemId, item.quantity + 1); }}><Plus className="size-3" /></Button>
                          <Button type="button" size="sm" variant="outline" disabled={disabled || busy || !itemId} className="h-8 text-[#B42318] hover:text-[#B42318]" aria-label={`Remove ${item.dishName}`} onClick={(e) => { e.preventDefault(); e.stopPropagation(); void remove(itemId); }}><Trash2 className="size-3.5" />Remove</Button>
                          {busy && <span className="text-xs text-muted-foreground">Updating...</span>}
                        </div>
                        {!itemId && <p className="mt-1 text-xs text-amber-700">Missing cart item id; refresh cart.</p>}
                      </div>
                      {money(item.subtotal) && <p className="shrink-0 font-medium text-foreground">{money(item.subtotal)}</p>}
                    </div>
                  );
                })}
              </div>
            </div>
          ))
        )}

        {!isEmpty && (
          <div className="flex items-center justify-between border-t border-border/70 pt-3 text-sm">
            <span className="text-muted-foreground">Subtotal ({localCart.totalItems ?? 0} item{(localCart.totalItems ?? 0) === 1 ? "" : "s"})</span>
            <span className="font-semibold text-foreground">{money(localCart.subtotal) ?? "—"}</span>
          </div>
        )}
      </CardContent>
    </Card>
  );
}
