import { MapPin } from "lucide-react";
import type { Address } from "@/lib/types/address";
import { AddressCard } from "./AddressCard";

type Props = {
  addresses: Address[];
  selectedAddressId?: string | null;
  onSelectForCheckout?: (address: Address) => void;
  onSetDefault?: (address: Address) => void;
  onEdit?: (address: Address) => void;
  onDelete?: (address: Address) => void;
  emptyMessage?: string;
};

export function AddressList({ addresses, selectedAddressId, onSelectForCheckout, onSetDefault, onEdit, onDelete, emptyMessage }: Props) {
  if (addresses.length === 0) {
    return (
      <div className="rounded-xl border border-dashed border-border/80 bg-[#FCFAFF] px-4 py-6 text-center">
        <div className="mx-auto mb-2 flex size-10 items-center justify-center rounded-xl bg-[#F3ECFF] text-[#7C3AED]"><MapPin className="size-5" /></div>
        <p className="text-sm font-medium text-foreground">No saved addresses</p>
        <p className="mt-1 text-xs text-muted-foreground">{emptyMessage ?? "Add an address through chat and Genie will save it after confirmation."}</p>
      </div>
    );
  }

  return (
    <div className="grid gap-3">
      {addresses.map((address) => (
        <AddressCard
          key={address.id}
          address={address}
          selected={selectedAddressId === address.id}
          onSelectForCheckout={onSelectForCheckout}
          onSetDefault={onSetDefault}
          onEdit={onEdit}
          onDelete={onDelete}
        />
      ))}
    </div>
  );
}
