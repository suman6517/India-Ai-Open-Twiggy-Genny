import { Clock, MapPin, Star } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import type { RestaurantSummary } from "@/lib/types/food";
import { cn } from "@/lib/utils";

function priceBandLabel(priceBand?: number | null): string | null {
  if (!priceBand || priceBand < 1) return null;
  return "₹".repeat(Math.min(4, Math.max(1, priceBand)));
}

export function RestaurantCard({ restaurant, className }: { restaurant: RestaurantSummary; className?: string }) {
  const price = priceBandLabel(restaurant.priceBand);
  return (
    <Card className={cn("overflow-hidden border-border/70 bg-white/80 backdrop-blur-sm transition-all hover:-translate-y-0.5 hover:shadow-card", className)}>
      <CardContent className="p-4">
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <h3 className="truncate font-display text-lg font-semibold text-foreground">{restaurant.name}</h3>
            <p className="mt-1 text-sm text-muted-foreground">
              {[restaurant.cuisine, restaurant.city].filter(Boolean).join(" • ") || "Restaurant details"}
            </p>
          </div>
          {typeof restaurant.rating === "number" || typeof restaurant.rating === "string" ? (
            <div className="inline-flex shrink-0 items-center gap-1 rounded-full bg-[#F7F2FF] px-2 py-1 text-xs font-medium text-[#6D28D9]">
              <Star className="size-3.5 fill-current" />
              {restaurant.rating}
            </div>
          ) : null}
        </div>

        {restaurant.description && (
          <p className="mt-3 line-clamp-2 text-sm leading-6 text-muted-foreground">{restaurant.description}</p>
        )}

        <div className="mt-4 flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
          {price && <span className="rounded-full bg-secondary px-2.5 py-1 font-medium text-foreground">{price}</span>}
          {typeof restaurant.isOpen === "boolean" && (
            <span className={cn("rounded-full px-2.5 py-1 font-medium", restaurant.isOpen ? "bg-[#ECFDF3] text-[#1F8A4C]" : "bg-[#FFF1F2] text-[#C44556]")}> 
              {restaurant.isOpen ? "Open now" : "Closed"}
            </span>
          )}
          {restaurant.openHours && (
            <span className="inline-flex items-center gap-1 rounded-full bg-secondary px-2.5 py-1">
              <Clock className="size-3" /> {restaurant.openHours}
            </span>
          )}
          {restaurant.city && !restaurant.cuisine && (
            <span className="inline-flex items-center gap-1 rounded-full bg-secondary px-2.5 py-1">
              <MapPin className="size-3" /> {restaurant.city}
            </span>
          )}
        </div>
      </CardContent>
    </Card>
  );
}
