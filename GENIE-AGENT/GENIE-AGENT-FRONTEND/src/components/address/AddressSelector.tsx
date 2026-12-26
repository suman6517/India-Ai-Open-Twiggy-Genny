import type { Address } from "@/lib/types/address";
import { AddressCard } from "./AddressCard";

type Props = {
  addresses: Address[];
  selectedAddressId?: string | null;
  onSelect: (address: Address) => void;
};

export function AddressSelector({ addresses, selectedAddressId, onSelect }: Props) {
  return (
    <div className="space-y-2" role="radiogroup" aria-label="Select delivery address for this order">
      <p className="text-xs text-muted-foreground">Selecting an address here is for this checkout only. It does not change your default address.</p>
      <div className="grid gap-3">
        {addresses.map((a) => (
          <AddressCard key={a.id} address={a} selected={selectedAddressId === a.id} compact onSelectForCheckout={onSelect} />
        ))}
      </div>
    </div>
  );
}
