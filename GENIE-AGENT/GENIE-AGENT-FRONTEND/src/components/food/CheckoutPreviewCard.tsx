import { AlertTriangle, MapPin, ReceiptText, ShieldCheck } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import type { CheckoutPreview } from "@/lib/types/food";

function money(value?: number | string | null): string | null {
  if (value === null || value === undefined || value === "") return null;
  const n = typeof value === "string" ? Number(value) : value;
  return Number.isFinite(n) ? `₹${n}` : String(value);
}

export function CheckoutPreviewCard({ preview }: { preview: CheckoutPreview }) {
  return (
    <Card className="border-border/70 bg-white/85 backdrop-blur-sm">
      <CardHeader className="pb-3">
        <CardTitle className="flex items-center gap-2 text-base">
          <span className="flex size-8 items-center justify-center rounded-lg bg-[#F3ECFF] text-[#7C3AED]"><ReceiptText className="size-4" /></span>
          Checkout preview
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        <div className="rounded-xl border border-[#F2E7C8] bg-[#FFFCF2] px-3 py-2.5 text-xs leading-5 text-[#8A5A00]">
          <p className="flex items-start gap-2"><AlertTriangle className="mt-0.5 size-3.5 shrink-0" />Preview only. This does not place an order. Explicit confirmation is required before placing any order.</p>
        </div>

        {(preview.address || preview.addressId) && (
          <div className="rounded-xl border border-border/70 bg-[#FCFAFF] p-3">
            <p className="flex items-center gap-2 text-xs font-medium uppercase tracking-wide text-muted-foreground"><MapPin className="size-3.5 text-[#7C3AED]" />Delivery address</p>
            {preview.address ? (
              <div className="mt-1 text-sm text-foreground">
                <p className="font-medium">{preview.address.label ? `${preview.address.label} ${preview.address.isDefault ? "(default)" : ""}` : "Selected address"}</p>
                <p className="mt-0.5 text-muted-foreground">{[preview.address.line1, preview.address.line2, preview.address.city, preview.address.state, preview.address.postalCode].filter(Boolean).join(", ")}</p>
                {preview.address.contactPhone && <p className="mt-1 text-xs text-muted-foreground">Phone: {preview.address.contactPhone}</p>}
              </div>
            ) : (
              <p className="mt-1 text-sm text-muted-foreground">Address ID: {preview.addressId}</p>
            )}
          </div>
        )}

        {preview.restaurantGroups.map((group) => (
          <div key={group.restaurantId} className="rounded-xl border border-border/70 bg-[#FCFAFF] p-3">
            <p className="text-sm font-medium text-foreground">{group.restaurantName}</p>
            <div className="mt-2 space-y-2">
              {group.items.map((item) => (
                <div key={`${item.dishId}-${item.dishName}`} className="flex items-start justify-between gap-3 text-sm">
                  <div>
                    <p className="text-foreground">{item.dishName}</p>
                    <p className="text-xs text-muted-foreground">Qty {item.quantity}{money(item.unitPrice) ? ` · ${money(item.unitPrice)} each` : ""}</p>
                  </div>
                  {money(item.lineTotal) && <p className="font-medium text-foreground">{money(item.lineTotal)}</p>}
                </div>
              ))}
            </div>
          </div>
        ))}

        <div className="space-y-1.5 border-t border-border/70 pt-3 text-sm">
          {money(preview.itemTotal) && <div className="flex justify-between"><span className="text-muted-foreground">Item total</span><span>{money(preview.itemTotal)}</span></div>}
          {money(preview.deliveryFee) && <div className="flex justify-between"><span className="text-muted-foreground">Delivery fee</span><span>{money(preview.deliveryFee)}</span></div>}
          {money(preview.taxes) && <div className="flex justify-between"><span className="text-muted-foreground">Taxes</span><span>{money(preview.taxes)}</span></div>}
          <div className="flex justify-between border-t border-border/60 pt-2 font-semibold text-foreground">
            <span>Grand total</span><span>{money(preview.grandTotal) ?? "—"}</span>
          </div>
        </div>

        {preview.confirmationRequired && (
          <p className="flex items-center gap-2 text-xs text-muted-foreground">
            <ShieldCheck className="size-3.5 text-[#7C3AED]" />
            Confirmation required in chat before order placement. No automatic order action.
          </p>
        )}
      </CardContent>
    </Card>
  );
}
