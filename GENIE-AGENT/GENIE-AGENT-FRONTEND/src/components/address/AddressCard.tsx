import { Building2, Home, MapPin, Phone, Star, Trash2, Pencil, CheckCircle2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import type { Address } from "@/lib/types/address";
import { cn } from "@/lib/utils";

function formatAddress(a: Address): string {
  return [a.line1, a.line2, a.city, a.state, a.postalCode].filter((v) => typeof v === "string" && v.trim()).join(", ");
}

export type AddressCardProps = {
  address: Address;
  selected?: boolean;
  compact?: boolean;
  onSelectForCheckout?: (address: Address) => void;
  onSetDefault?: (address: Address) => void;
  onEdit?: (address: Address) => void;
  onDelete?: (address: Address) => void;
};

export function AddressCard({ address, selected, compact, onSelectForCheckout, onSetDefault, onEdit, onDelete }: AddressCardProps) {
  const l = (address.label || "").toUpperCase();
  const Icon = l === "HOME" ? Home : l === "WORK" ? Building2 : MapPin;
  const label = (address.label || "Address").toUpperCase();
  const lines = formatAddress(address);

  return (
    <Card className={cn("border-border/70 bg-white/85 backdrop-blur-sm transition-shadow", selected && "ring-2 ring-[#A78BFA] shadow-[0_10px_30px_-18px_rgba(124,58,237,0.45)]")}>
      <CardContent className={cn("p-4", compact && "p-3")}>
        <div className="flex items-start justify-between gap-3">
          <div className="flex min-w-0 items-start gap-3">
            <div className="mt-0.5 flex size-9 shrink-0 items-center justify-center rounded-xl bg-[#F3ECFF] text-[#7C3AED]">
              <Icon className="size-4" />
            </div>
            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-2">
                <p className="text-sm font-semibold text-foreground">{label}</p>
                {address.isDefault ? <span className="inline-flex items-center rounded-full bg-[#EFE7FF] px-2 py-0.5 text-[11px] font-medium text-[#6D28D9]">Default</span> : null}
                {selected ? <span className="inline-flex items-center rounded-full bg-[#ECFDF5] px-2 py-0.5 text-[11px] font-medium text-[#047857]">Selected</span> : null}
              </div>
              <p className="mt-1 text-sm leading-6 text-muted-foreground break-words">{lines || "Address details unavailable"}</p>
              {address.contactPhone ? (
                <p className="mt-1 flex items-center gap-1.5 text-xs text-muted-foreground"><Phone className="size-3.5" />{address.contactPhone}</p>
              ) : null}
            </div>
          </div>
        </div>

        {(onSelectForCheckout || onSetDefault || onEdit || onDelete) && (
          <div className="mt-3 flex flex-wrap gap-2 border-t border-border/60 pt-3">
            {onSelectForCheckout && (
              <Button type="button" size="sm" variant={selected ? "secondary" : "default"} className={cn(!selected && "bg-[#7C3AED] hover:bg-[#6D28D9]")} onClick={() => onSelectForCheckout(address)}>
                <CheckCircle2 className="size-3.5" />{selected ? "Selected for checkout" : "Use for this order"}
              </Button>
            )}
            {onSetDefault && !address.isDefault && (
              <Button type="button" size="sm" variant="outline" onClick={() => onSetDefault(address)}>
                <Star className="size-3.5" />Set default
              </Button>
            )}
            {onEdit && (
              <Button type="button" size="sm" variant="outline" onClick={() => onEdit(address)}>
                <Pencil className="size-3.5" />Edit
              </Button>
            )}
            {onDelete && (
              <Button type="button" size="sm" variant="outline" className="text-[#B42318] hover:text-[#B42318]" onClick={() => onDelete(address)}>
                <Trash2 className="size-3.5" />Delete
              </Button>
            )}
          </div>
        )}
      </CardContent>
    </Card>
  );
}
