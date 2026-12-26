import { CheckCircle2, Clock3, ReceiptText } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import type { OrderStatus } from "@/lib/types/food";

function money(value?: number | string | null): string | null {
  if (value === null || value === undefined || value === "") return null;
  const n = typeof value === "string" ? Number(value) : value;
  return Number.isFinite(n) ? `₹${n}` : String(value);
}

export function OrderSummaryCard({ order }: { order: OrderStatus }) {
  return (
    <Card className="border-border/70 bg-white/85 backdrop-blur-sm">
      <CardHeader className="pb-3">
        <CardTitle className="flex items-center gap-2 text-base">
          <span className="flex size-8 items-center justify-center rounded-lg bg-[#F3ECFF] text-[#7C3AED]"><ReceiptText className="size-4" /></span>
          Order {order.orderId}
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        <div className="flex flex-wrap gap-2 text-xs">
          {order.status && (
            <span className="inline-flex items-center gap-1 rounded-full bg-[#F7F2FF] px-2.5 py-1 font-medium text-[#6D28D9]">
              <Clock3 className="size-3" /> {order.status}
            </span>
          )}
          {money(order.total) && <span className="rounded-full bg-secondary px-2.5 py-1 font-medium text-foreground">Total: {money(order.total)}</span>}
        </div>
        {order.items && order.items.length > 0 && (
          <div className="space-y-2">
            {order.items.map((item, i) => (
              <div key={`${item.name}-${i}`} className="flex items-center justify-between gap-3 text-sm">
                <span className="text-foreground">{item.quantity} × {item.name}</span>
                {money(item.price) && <span className="text-muted-foreground">{money(item.price)}</span>}
              </div>
            ))}
          </div>
        )}
        <p className="flex items-center gap-2 text-xs text-muted-foreground">
          <CheckCircle2 className="size-3.5 text-[#7C3AED]" />
          Order details shown from backend response only.
        </p>
      </CardContent>
    </Card>
  );
}
