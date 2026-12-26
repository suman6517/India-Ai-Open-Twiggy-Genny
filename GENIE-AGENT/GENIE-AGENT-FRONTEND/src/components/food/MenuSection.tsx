import { DishCard } from "@/components/food/DishCard";
import type { MenuDish } from "@/lib/types/food";

export function MenuSection({ title, dishes }: { title?: string; dishes: MenuDish[] }) {
  return (
    <section className="space-y-3">
      {title && <h3 className="font-display text-lg font-semibold text-foreground">{title}</h3>}
      {dishes.length === 0 ? (
        <div className="rounded-xl border border-dashed border-border bg-secondary/30 px-4 py-6 text-sm text-muted-foreground">
          No menu items available.
        </div>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2">
          {dishes.map((dish) => <DishCard key={dish.id} dish={dish} />)}
        </div>
      )}
    </section>
  );
}
