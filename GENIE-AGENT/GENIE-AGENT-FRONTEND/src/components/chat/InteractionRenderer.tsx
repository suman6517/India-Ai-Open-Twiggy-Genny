import { useMemo, useState } from "react";
import { Check, Clock, Send, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { cn } from "@/lib/utils";
import type { PendingInteraction, InteractionOption, InteractionField, InteractionSubmission } from "@/lib/types/interaction";

export type InteractionSubmitPayload = {
  message: string;
  interaction_response: InteractionSubmission;
};

type Props = {
  interaction: PendingInteraction;
  disabled?: boolean;
  submitted?: boolean;
  onSubmit: (payload: InteractionSubmitPayload) => void;
};

function isExpired(expiresAt?: string | null): boolean {
  if (!expiresAt) return false;
  const t = Date.parse(expiresAt);
  return Number.isFinite(t) && t < Date.now();
}

function fieldDefault(field: InteractionField): string {
  return field.value ?? "";
}

export function InteractionRenderer({ interaction, disabled, submitted, onSubmit }: Props) {
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [formValues, setFormValues] = useState<Record<string, string>>(() => {
    const init: Record<string, string> = {};
    for (const f of interaction.fields ?? []) init[f.name] = fieldDefault(f);
    return init;
  });
  const [quantity, setQuantity] = useState<number>(() => {
    const q = interaction.context?.quantity;
    return typeof q === "number" && Number.isFinite(q) ? q : 1;
  });
  const [localError, setLocalError] = useState<string | null>(null);

  const expired = useMemo(() => isExpired(interaction.expires_at), [interaction.expires_at]);
  const isDisabled = Boolean(disabled) || expired || Boolean(submitted);

  const emit = (message: string, response: Omit<InteractionSubmission, "interaction_id">) => {
    if (isDisabled || !message.trim()) return;
    setLocalError(null);
    onSubmit({ message: message.trim(), interaction_response: { interaction_id: interaction.interaction_id, ...response } });
  };

  const toggleMulti = (id: string) => {
    setSelectedIds((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
  };

  const submitSingle = (opt: InteractionOption) => {
    emit(opt.label, { selected_option_id: opt.id });
  };

  const submitMulti = () => {
    const opts = (interaction.options ?? []).filter((o) => selectedIds.includes(o.id));
    if (opts.length === 0) { setLocalError("Please select at least one option."); return; }
    emit(opts.map((o) => o.label).join(", "), { selected_option_ids: opts.map((o) => o.id) });
  };

  const submitForm = (e: React.FormEvent) => {
    e.preventDefault();
    const fields = interaction.fields ?? [];
    for (const f of fields) {
      if (f.required && !String(formValues[f.name] ?? "").trim()) {
        setLocalError(`${f.label} is required.`);
        return;
      }
    }
    const values: Record<string, string> = {};
    for (const f of fields) {
      const v = String(formValues[f.name] ?? "").trim();
      if (v) values[f.name] = v;
    }
    const summary = Object.entries(values).map(([k, v]) => `${k}: ${v}`).join("\n");
    emit(summary || "Submitted details", { form_values: values });
  };

  const submitQuantity = () => {
    const q = Math.max(0, Math.floor(quantity));
    emit(`Quantity: ${q}`, { quantity: q });
  };

  const submitConfirmation = (yes: boolean) => {
    const options = interaction.options ?? [];
    const match = options.find((o) => {
      const hay = `${o.id} ${o.label} ${o.value ?? ""}`.toLowerCase();
      return yes ? /(yes|confirm|accept)/.test(hay) : /(no|cancel|reject|decline)/.test(hay);
    });
    if (match) {
      emit(match.label, { selected_option_id: match.id });
      return;
    }
    // Fallback: send selected_option_id as yes/no (backend validates)
    emit(yes ? "Yes" : "No", { selected_option_id: yes ? "yes" : "no" });
  };

  return (
    <div className="mt-3 rounded-xl border border-[#E8DEF8] bg-[#FCFAFF] p-3">
      <div className="flex items-start justify-between gap-3">
        <p className="text-sm font-medium text-foreground">{interaction.prompt}</p>
        {expired && <span className="inline-flex items-center gap-1 rounded-full bg-[#FFF7ED] px-2 py-0.5 text-[11px] text-[#C2410C]"><Clock className="size-3" />Expired</span>}
        {submitted && !expired && <span className="inline-flex items-center gap-1 rounded-full bg-[#ECFDF5] px-2 py-0.5 text-[11px] text-[#047857]"><Check className="size-3" />Submitted</span>}
      </div>

      {interaction.allow_text_input !== false && !submitted && !expired && (
        <p className="mt-1 text-[11px] text-muted-foreground">You can also type your answer in chat.</p>
      )}

      {(interaction.kind === "single_select" || interaction.kind === "clarification") && (
        <div className="mt-3 grid gap-2 sm:grid-cols-2">
          {(interaction.options ?? []).map((opt) => (
            <button key={opt.id} type="button" disabled={isDisabled} onClick={() => submitSingle(opt)}
              className="rounded-xl border border-border/80 bg-white px-3 py-2.5 text-left text-sm transition-all hover:border-[#D8C8F8] hover:bg-[#FAF7FF] disabled:cursor-not-allowed disabled:opacity-60">
              <span className="block font-medium text-foreground">{opt.label}</span>
              {opt.description && <span className="mt-0.5 block text-xs text-muted-foreground">{opt.description}</span>}
            </button>
          ))}
        </div>
      )}

      {interaction.kind === "multi_select" && (
        <div className="mt-3 space-y-2">
          <div className="grid gap-2 sm:grid-cols-2">
            {(interaction.options ?? []).map((opt) => {
              const active = selectedIds.includes(opt.id);
              return (
                <button key={opt.id} type="button" disabled={isDisabled} onClick={() => toggleMulti(opt.id)}
                  className={cn("rounded-xl border px-3 py-2.5 text-left text-sm transition-all disabled:cursor-not-allowed disabled:opacity-60",
                    active ? "border-[#C4B5FD] bg-[#F3ECFF] text-[#6D28D9]" : "border-border/80 bg-white hover:border-[#D8C8F8]")}>
                  <span className="block font-medium">{opt.label}</span>
                  {opt.description && <span className="mt-0.5 block text-xs text-muted-foreground">{opt.description}</span>}
                </button>
              );
            })}
          </div>
          <Button type="button" size="sm" className="bg-[#7C3AED] hover:bg-[#6D28D9]" disabled={isDisabled} onClick={submitMulti}>
            <Send className="size-3.5" />Confirm selection
          </Button>
        </div>
      )}

      {interaction.kind === "form" && (
        <form className="mt-3 space-y-3" onSubmit={submitForm}>
          {(interaction.fields ?? []).map((field) => (
            <div key={field.name} className="space-y-1.5">
              <Label htmlFor={`int-${interaction.interaction_id}-${field.name}`}>
                {field.label}{field.required ? <span className="text-destructive"> *</span> : null}
              </Label>
              {field.type === "select" ? (
                <select id={`int-${interaction.interaction_id}-${field.name}`} className="h-9 w-full rounded-md border border-input bg-transparent px-3 text-sm"
                  value={formValues[field.name] ?? ""} onChange={(e) => setFormValues((p) => ({ ...p, [field.name]: e.target.value }))} disabled={isDisabled}>
                  <option value="">Select...</option>
                  {(field.options ?? []).map((o) => <option key={o.id} value={o.value ?? o.id}>{o.label}</option>)}
                </select>
              ) : (
                <Input id={`int-${interaction.interaction_id}-${field.name}`}
                  type={field.type === "number" ? "number" : field.type === "phone" ? "tel" : "text"}
                  inputMode={field.type === "postal_code" || field.type === "number" ? "numeric" : undefined}
                  placeholder={field.placeholder ?? undefined} value={formValues[field.name] ?? ""}
                  onChange={(e) => setFormValues((p) => ({ ...p, [field.name]: e.target.value }))} disabled={isDisabled} />
              )}
            </div>
          ))}
          <Button type="submit" size="sm" className="bg-[#7C3AED] hover:bg-[#6D28D9]" disabled={isDisabled}>
            <Send className="size-3.5" />Submit details
          </Button>
        </form>
      )}

      {interaction.kind === "quantity_select" && (
        <div className="mt-3 flex flex-wrap items-center gap-3">
          <div className="inline-flex items-center rounded-xl border border-border/80 bg-white">
            <button type="button" className="px-3 py-2 text-sm disabled:opacity-50" disabled={isDisabled || quantity <= 0} onClick={() => setQuantity((q) => Math.max(0, q - 1))} aria-label="Decrease quantity">-</button>
            <span className="min-w-10 px-2 text-center text-sm font-medium">{quantity}</span>
            <button type="button" className="px-3 py-2 text-sm disabled:opacity-50" disabled={isDisabled} onClick={() => setQuantity((q) => q + 1)} aria-label="Increase quantity">+</button>
          </div>
          <Button type="button" size="sm" className="bg-[#7C3AED] hover:bg-[#6D28D9]" disabled={isDisabled} onClick={submitQuantity}>Confirm quantity</Button>
        </div>
      )}

      {interaction.kind === "confirmation" && (
        <div className="mt-3 flex flex-wrap gap-2">
          <Button type="button" size="sm" className="bg-[#7C3AED] hover:bg-[#6D28D9]" disabled={isDisabled} onClick={() => submitConfirmation(true)}><Check className="size-3.5" />Yes, confirm</Button>
          <Button type="button" size="sm" variant="outline" disabled={isDisabled} onClick={() => submitConfirmation(false)}><X className="size-3.5" />No, cancel</Button>
        </div>
      )}

      {interaction.kind === "text" && null}
      {localError && <p className="mt-2 text-xs text-destructive">{localError}</p>}
      {expired && <p className="mt-2 text-xs text-[#C2410C]">This interaction has expired. Please continue in chat.</p>}
      {submitted && !expired && <p className="mt-2 text-xs text-muted-foreground">Selection sent. Waiting for Genie...</p>}
    </div>
  );
}
