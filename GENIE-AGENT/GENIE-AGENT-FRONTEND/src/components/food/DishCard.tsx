import { AlertTriangle, Flame, Leaf } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import type { MenuDish } from "@/lib/types/food";
import { cn } from "@/lib/utils";

function formatPrice(price?: number | string | null): string | null {
  if (price === null || price === undefined || price === "") return null;
  const n = typeof price === "string" ? Number(price) : price;
  if (Number.isFinite(n)) return `₹${n}`;
  return String(price);
}

function vegLabel(vegType?: string) {
  if (!vegType) return null;
  if (vegType === "VEG") return { label: "Veg", className: "bg-[#ECFDF3] text-[#1F8A4C] border-[#BFE7CF]" };
  if (vegType === "NONVEG") return { label: "Non-veg", className: "bg-[#FFF1F2] text-[#C44556] border-[#F3D2D6]" };
  if (vegType === "EGG") return { label: "Egg", className: "bg-[#FFF8EB] text-[#B86A1B] border-[#F2DEB8]" };
  return { label: vegType, className: "bg-secondary text-muted-foreground border-border" };
}

export function DishCard({ dish, className }: { dish: MenuDish; className?: string }) {
  const price = formatPrice(dish.price);
  const veg = vegLabel(dish.vegType);
  const allergensKnown = dish.allergensDeclared === true;
  const allergens = dish.allergens ?? [];

  return (
    <Card className={cn("border-border/70 bg-white/80 backdrop-blur-sm", className)}>
      <CardContent className="p-4">
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <div className="flex items-center gap-2">
              {veg && <span className={cn("inline-flex rounded-md border px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide", veg.className)}>{veg.label}</span>}
              {dish.jainFriendly && <span className="inline-flex items-center gap-1 rounded-md bg-[#F3ECFF] px-1.5 py-0.5 text-[10px] font-medium text-[#7C3AED]"><Leaf className="size-3" />Jain</span>}
            </div>
            <h3 className="mt-2 font-medium text-foreground">{dish.name}</h3>
            {dish.restaurantName && <p className="mt-0.5 text-xs text-muted-foreground">{dish.restaurantName}</p>}
          </div>
          {price && <p className="shrink-0 text-sm font-semibold text-foreground">{price}</p>}
        </div>

        <div className="mt-3 flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
          {typeof dish.isAvailable === "boolean" && (
            <span className={cn("rounded-full px-2 py-0.5", dish.isAvailable ? "bg-[#ECFDF3] text-[#1F8A4C]" : "bg-[#FFF1F2] text-[#C44556]")}>{dish.isAvailable ? "Available" : "Unavailable"}</span>
          )}
          {typeof dish.spiceLevel === "number" && dish.spiceLevel > 0 && (
            <span className="inline-flex items-center gap-1 rounded-full bg-secondary px-2 py-0.5"><Flame className="size-3 text-[#F97316]" />Spice {dish.spiceLevel}/5</span>
          )}
          {typeof dish.prepMinutes === "number" && <span className="rounded-full bg-secondary px-2 py-0.5">{dish.prepMinutes} min</span>}
        </div>

        <div className="mt-3 rounded-xl border border-border/70 bg-[#FCFAFF] px-3 py-2">
          <p className="text-[11px] font-medium uppercase tracking-[0.12em] text-muted-foreground">Allergens</p>
          {!allergensKnown ? (
            <p className="mt-1 flex items-start gap-1.5 text-xs leading-5 text-[#A16207]">
              <AlertTriangle className="mt-0.5 size-3.5 shrink-0" />
              Allergen information not declared. Do not treat this item as safe.
            </p>
          ) : allergens.length > 0 ? (
            <div className="mt-1.5 flex flex-wrap gap-1.5">
              {allergens.map((a) => (
                <span key={a} className="rounded-full bg-[#FFF1F2] px-2 py-0.5 text-[11px] text-[#BE3B4A]">{a}</span>
              ))}
            </div>
          ) : (
            <p className="mt-1 text-xs text-muted-foreground">Declared: none listed (still confirm if you have severe allergies).</p>
          )}
        </div>
      </CardContent>
    </Card>
  );
}
