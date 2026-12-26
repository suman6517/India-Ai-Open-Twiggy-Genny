import { PackageCheck } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import type { OrderTracking } from "@/lib/types/food";

export function OrderTrackingCard({ tracking }: { tracking: OrderTracking }) {
  const history = tracking.statusHistory ?? [];
  return (
    <Card className="border-border/70 bg-white/85 backdrop-blur-sm">
      <CardHeader className="pb-3">
        <CardTitle className="flex items-center gap-2 text-base">
          <span className="flex size-8 items-center justify-center rounded-lg bg-[#F3ECFF] text-[#7C3AED]"><PackageCheck className="size-4" /></span>
          Order tracking
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        <div className="text-sm">
          <p className="font-medium text-foreground">Order {tracking.orderId}</p>
          <p className="text-muted-foreground">Current status: <span className="font-medium text-foreground">{tracking.status}</span></p>
          {tracking.restaurantName && <p className="text-muted-foreground">Restaurant: {tracking.restaurantName}</p>}
        </div>
        <div className="space-y-2">
          {history.length === 0 ? (
            <p className="text-sm text-muted-foreground">No status history available.</p>
          ) : history.map((entry, i) => (
            <div key={`${entry.toStatus}-${entry.changedAt ?? i}`} className="flex gap-3 text-sm">
              <div className="mt-1.5 size-2 shrink-0 rounded-full bg-[#A855F7]" />
              <div>
                <p className="text-foreground">{entry.toStatus}{entry.fromStatus ? <span className="text-muted-foreground"> (from {entry.fromStatus})</span> : null}</p>
                {(entry.changedAt || entry.note) && <p className="text-xs text-muted-foreground">{[entry.changedAt, entry.note].filter(Boolean).join(" · ")}</p>}
              </div>
            </div>
          ))}
        </div>
        <p className="text-xs text-muted-foreground">Status shown from backend tracking data only. No live GPS/location is fabricated.</p>
      </CardContent>
    </Card>
  );
}
