import { useMemo, useState } from "react";
import { Plus, MapPin } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import type { Address } from "@/lib/types/address";
import { AddressForm, type AddressFormValues } from "./AddressForm";
import { AddressList } from "./AddressList";
import { AddressConfirmationDialog } from "./AddressConfirmationDialog";

type PendingAction =
  | { kind: "delete"; address: Address; instruction: string }
  | { kind: "set_default"; address: Address; instruction: string }
  | { kind: "select_checkout"; address: Address; instruction: string }
  | { kind: "create"; values: AddressFormValues; instruction: string }
  | { kind: "update"; address: Address; values: AddressFormValues; instruction: string };

function createInstruction(values: AddressFormValues): string {
  const parts = [
    "Please add a new delivery address.",
    `label: ${values.label}`,
    `line1: ${values.line1}`,
    values.line2 ? `line2: ${values.line2}` : null,
    `city: ${values.city}`,
    values.state ? `state: ${values.state}` : null,
    values.postalCode ? `postalCode: ${values.postalCode}` : null,
    values.contactPhone ? `contactPhone: ${values.contactPhone}` : null,
    values.isDefault ? "Make this the default address." : null,
  ].filter(Boolean);
  return parts.join("\n");
}

function updateInstruction(address: Address, values: AddressFormValues): string {
  const parts = [
    `Please update my address ${address.id}.`,
    `label: ${values.label}`,
    `line1: ${values.line1}`,
    values.line2 ? `line2: ${values.line2}` : null,
    `city: ${values.city}`,
    values.state ? `state: ${values.state}` : null,
    values.postalCode ? `postalCode: ${values.postalCode}` : null,
    values.contactPhone ? `contactPhone: ${values.contactPhone}` : null,
  ].filter(Boolean);
  return parts.join("\n");
}

type Props = {
  addresses: Address[];
  selectedAddressId?: string | null;
  onComposeInstruction: (instruction: string) => void;
  onSubmitInstruction?: (instruction: string) => void;
  mode?: "manage" | "checkout";
};

export function AddressManagementPanel({ addresses, selectedAddressId, onComposeInstruction, onSubmitInstruction, mode = "manage" }: Props) {
  const [showAdd, setShowAdd] = useState(false);
  const [editing, setEditing] = useState<Address | null>(null);
  const [pending, setPending] = useState<PendingAction | null>(null);

  const title = mode === "checkout" ? "Delivery address" : "Saved addresses";
  const sorted = useMemo(() => [...addresses].sort((a, b) => Number(Boolean(b.isDefault)) - Number(Boolean(a.isDefault))), [addresses]);

  function confirmPending() {
    if (!pending) return;
    // select_checkout should be a single direct action; others compose for review.
    if (pending.kind === "select_checkout" && onSubmitInstruction) {
      onSubmitInstruction(pending.instruction);
    } else {
      onComposeInstruction(pending.instruction);
    }
    setPending(null);
    setShowAdd(false);
    setEditing(null);
  }

  return (
    <Card className="border-border/70 bg-white/85 backdrop-blur-sm">
      <CardHeader className="pb-3">
        <div className="flex items-center justify-between gap-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <span className="flex size-8 items-center justify-center rounded-lg bg-[#F3ECFF] text-[#7C3AED]"><MapPin className="size-4" /></span>
            {title}
          </CardTitle>
          {!showAdd && !editing && (
            <Button type="button" size="sm" variant="outline" onClick={() => setShowAdd(true)}>
              <Plus className="size-3.5" />Add address
            </Button>
          )}
        </div>
        {mode === "checkout" && <p className="text-xs text-muted-foreground">Choose an address for this order. This will not change your default address.</p>}
      </CardHeader>
      <CardContent className="space-y-4">
        {showAdd && (
          <div className="rounded-xl border border-border/70 bg-[#FCFAFF] p-3">
            <p className="mb-3 text-sm font-medium">New address</p>
            <AddressForm mode="create" onCancel={() => setShowAdd(false)} onSubmit={(values) => setPending({ kind: "create", values, instruction: createInstruction(values) })} />
          </div>
        )}

        {editing && (
          <div className="rounded-xl border border-border/70 bg-[#FCFAFF] p-3">
            <p className="mb-3 text-sm font-medium">Edit address</p>
            <AddressForm mode="edit" initial={editing} onCancel={() => setEditing(null)} onSubmit={(values) => setPending({ kind: "update", address: editing, values, instruction: updateInstruction(editing, values) })} />
          </div>
        )}

        <AddressList
          addresses={sorted}
          selectedAddressId={selectedAddressId}
          onSelectForCheckout={(address) => setPending({ kind: "select_checkout", address, instruction: `Please use address ${address.id} for this checkout.` })}
          onSetDefault={(address) => setPending({ kind: "set_default", address, instruction: `Please set address ${address.id} as my default address.` })}
          onEdit={(address) => { setShowAdd(false); setEditing(address); }}
          onDelete={(address) => setPending({ kind: "delete", address, instruction: `Please delete address ${address.id}.` })}
        />

        <p className="text-xs text-muted-foreground">Actions are sent to Genie as chat instructions. Genie will ask for explicit confirmation before any address change.</p>
      </CardContent>

      <AddressConfirmationDialog
        open={pending !== null}
        title={pending?.kind === "delete" ? "Delete address" : pending?.kind === "set_default" ? "Set default address" : pending?.kind === "select_checkout" ? "Use address for this checkout" : pending?.kind === "update" ? "Update address" : "Add new address"}
        description={pending?.kind === "select_checkout" ? "This adds an instruction to chat to use this address for the current checkout only. Your default address will not change. Genie will ask for explicit confirmation before taking action." : "Review the instruction below. This will add it to the chat composer; you still need to send it, and Genie will ask for explicit confirmation before making the change."}
        instructionPreview={pending?.instruction ?? ""}
        confirmLabel="Continue in chat"
        onCancel={() => setPending(null)}
        onConfirm={confirmPending}
      />
    </Card>
  );
}
