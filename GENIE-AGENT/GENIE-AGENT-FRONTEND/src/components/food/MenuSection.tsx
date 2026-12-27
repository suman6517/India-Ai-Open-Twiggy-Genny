import { useMemo, useState } from "react";
import { DishCard } from "@/components/food/DishCard";
import { Button } from "@/components/ui/button";
import type { MenuDish } from "@/lib/types/food";

type Props = {
  title?: string;
  dishes: MenuDish[];
  onSubmitInstruction?: (instruction: string) => void;
};

export function MenuSection({ title, dishes, onSubmitInstruction }: Props) {
  const [selected, setSelected] = useState<Record<string, number>>({});
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const duplicateNames = useMemo(() => {
    const counts = new Map<string, number>();
    for (const d of dishes) counts.set(d.name.trim().toLowerCase(), (counts.get(d.name.trim().toLowerCase()) ?? 0) + 1);
    return new Set([...counts.entries()].filter(([, c]) => c > 1).map(([n]) => n));
  }, [dishes]);

  const selectedItems = dishes.filter((d) => (selected[d.id] ?? 0) > 0);
  const selectedCount = selectedItems.reduce((n, d) => n + (selected[d.id] ?? 0), 0);

  const toggle = (dish: MenuDish) => {
    if (dish.isAvailable === false) return;
    // duplicates allowed to select individually (they are different IDs); the "variant" concern is handled by showing full name+id+price
    setSelected((prev) => {
      const next = { ...prev };
      if (next[dish.id]) delete next[dish.id];
      else next[dish.id] = 1;
      return next;
    });
    setError(null);
  };

  const setQty = (dishId: string, qty: number) => {
    setSelected((prev) => {
      const next = { ...prev };
      if (qty <= 0) delete next[dishId];
      else next[dishId] = Math.min(99, Math.floor(qty));
      return next;
    });
  };

  const submit = () => {
    if (!onSubmitInstruction || selectedItems.length === 0 || submitting) return;
    // Build explicit instruction with exact IDs.
    const parts = selectedItems.map((d) => {
      const qty = selected[d.id] ?? 1;
      const rid = d.restaurantId ? ` restaurant_id=${d.restaurantId}` : "";
      return `${d.name} (dish_id=${d.id}${rid}) x${qty}`;
    });
    const msg = `Add these selected dishes to cart: ${parts.join("; ")}. Use exact dish IDs and quantities.`;
    setSubmitting(true);
    setError(null);
    try {
      onSubmitInstruction(msg);
      // clear local selection; actual cart refresh comes from backend response
      setSelected({});
    } catch {
      setError("Could not submit selected dishes. Please try again.");
    } finally {
      // allow future submits after parent handles send state
      setTimeout(() => setSubmitting(false), 300);
    }
  };

  return (
    <section className="space-y-3">
      {title && <h3 className="font-display text-lg font-semibold text-foreground">{title}</h3>}
      {dishes.length === 0 ? (
        <div className="rounded-xl border border-dashed border-border bg-secondary/30 px-4 py-6 text-sm text-muted-foreground">
          No menu items available.
        </div>
      ) : (
        <>
          <div className="grid gap-3 sm:grid-cols-2">
            {dishes.map((dish) => {
              const isDuplicate = duplicateNames.has(dish.name.trim().toLowerCase());
              const isSelected = (selected[dish.id] ?? 0) > 0;
              const unavailable = dish.isAvailable === false;
              return (
                <div key={dish.id} className="relative">
                  <label className={`absolute left-3 top-3 z-10 flex items-center gap-2 rounded-md bg-white/90 px-2 py-1 text-xs shadow-sm ${unavailable ? "opacity-60 cursor-not-allowed" : "cursor-pointer"}`}>
                    <input
                      type="checkbox"
                      aria-label={`Select ${dish.name}`}
                      checked={isSelected}
                      disabled={unavailable}
                      onChange={() => toggle(dish)}
                    />
                    <span>{unavailable ? "Unavailable" : "Select"}</span>
                  </label>
                  {isDuplicate && (
                    <div className="absolute right-3 top-3 z-10 rounded-md bg-amber-50 px-2 py-1 text-[10px] text-amber-800 border border-amber-200">
                      Variant: choose exact item
                    </div>
                  )}
                  <div className={isSelected ? "ring-2 ring-[#FF7A59] rounded-xl" : ""}>
                    <DishCard dish={dish} />
                  </div>
                  {isSelected && (
                    <div className="mt-2 flex items-center gap-2 px-1">
                      <span className="text-xs text-muted-foreground">Qty</span>
                      <button type="button" className="h-7 w-7 rounded border text-sm" aria-label={`Decrease quantity for ${dish.name}`} onClick={() => setQty(dish.id, (selected[dish.id] ?? 1) - 1)}>-</button>
                      <input
                        aria-label={`Quantity for ${dish.name}`}
                        className="h-7 w-14 rounded border px-2 text-sm"
                        type="number"
                        min={1}
                        max={99}
                        value={selected[dish.id] ?? 1}
                        onChange={(e) => setQty(dish.id, Number(e.target.value || 1))}
                      />
                      <button type="button" className="h-7 w-7 rounded border text-sm" aria-label={`Increase quantity for ${dish.name}`} onClick={() => setQty(dish.id, (selected[dish.id] ?? 1) + 1)}>+</button>
                      <span className="text-[11px] text-muted-foreground truncate">ID: {dish.id}</span>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
          <div className="flex flex-wrap items-center gap-3 rounded-xl border border-border/70 bg-white/70 px-3 py-3">
            <div className="text-sm text-muted-foreground">
              Selected: <span className="font-medium text-foreground">{selectedItems.length}</span> item(s), qty <span className="font-medium text-foreground">{selectedCount}</span>
            </div>
            <Button type="button" onClick={submit} disabled={!onSubmitInstruction || selectedItems.length === 0 || submitting}>
              {submitting ? "Adding..." : "Add selected dishes to cart"}
            </Button>
            {!onSubmitInstruction && <span className="text-xs text-muted-foreground">Send a message to enable cart actions.</span>}
            {error && <span className="text-xs text-red-600">{error}</span>}
          </div>
        </>
      )}
    </section>
  );
}
