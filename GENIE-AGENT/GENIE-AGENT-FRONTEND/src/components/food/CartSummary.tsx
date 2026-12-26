import { ShoppingBag } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import type { Cart } from "@/lib/types/food";

function money(value?: number | string | null): string | null {
  if (value === null || value === undefined || value === "") return null;
  const n = typeof value === "string" ? Number(value) : value;
  return Number.isFinite(n) ? `₹${n}` : String(value);
}

export function CartSummary({ cart }: { cart: Cart }) {
  const groups = cart.restaurantGroups ?? [];
  const isEmpty = groups.length === 0 || (cart.totalItems ?? 0) === 0;

  return (
    <Card className="border-border/70 bg-white/85 backdrop-blur-sm">
      <CardHeader className="pb-3">
        <CardTitle className="flex items-center gap-2 text-base">
          <span className="flex size-8 items-center justify-center rounded-lg bg-[#F3ECFF] text-[#7C3AED]"><ShoppingBag className="size-4" /></span>
          Your cart
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {isEmpty ? (
          <div className="rounded-xl border border-dashed border-border bg-secondary/30 px-4 py-6 text-center text-sm text-muted-foreground">
            Your cart is empty. Ask Genie to add a dish when you’re ready.
          </div>
        ) : (
          groups.map((group) => (
            <div key={group.restaurantId} className="rounded-xl border border-border/70 bg-[#FCFAFF] p-3">
              <p className="text-sm font-medium text-foreground">{group.restaurantName}</p>
              <div className="mt-2 space-y-2">
                {group.items.map((item) => (
                  <div key={item.itemId ?? `${item.dishId}-${item.dishName}`} className="flex items-start justify-between gap-3 text-sm">
                    <div className="min-w-0">
                      <p className="text-foreground">{item.dishName}</p>
                      <p className="text-xs text-muted-foreground">Qty {item.quantity}{money(item.unitPrice) ? ` · ${money(item.unitPrice)} each` : ""}</p>
                    </div>
                    {money(item.subtotal) && <p className="shrink-0 font-medium text-foreground">{money(item.subtotal)}</p>}
                  </div>
                ))}
              </div>
            </div>
          ))
        )}

        {!isEmpty && (
          <div className="flex items-center justify-between border-t border-border/70 pt-3 text-sm">
            <span className="text-muted-foreground">Subtotal ({cart.totalItems ?? 0} item{(cart.totalItems ?? 0) === 1 ? "" : "s"})</span>
            <span className="font-semibold text-foreground">{money(cart.subtotal) ?? "—"}</span>
          </div>
        )}
      </CardContent>
    </Card>
  );
}
