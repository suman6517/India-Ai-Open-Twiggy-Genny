import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";
import { z } from "zod";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import type { Address } from "@/lib/types/address";

const schema = z.object({
  label: z.enum(["HOME", "WORK", "OTHER"]),
  line1: z.string().trim().min(1, "Address line 1 is required").max(120, "Address line 1 is too long"),
  line2: z.string().trim().max(120, "Address line 2 is too long").optional().or(z.literal("")),
  city: z.string().trim().min(1, "City is required").max(80, "City is too long"),
  state: z.string().trim().max(80, "State is too long").optional().or(z.literal("")),
  postalCode: z.string().trim().regex(/^\d{6}$/, "Postal code must be 6 digits").optional().or(z.literal("")),
  contactPhone: z.string().trim().regex(/^\+?[0-9]{7,15}$/, "Enter a valid phone number").optional().or(z.literal("")),
  isDefault: z.boolean().optional(),
});

export type AddressFormValues = z.infer<typeof schema>;

type Props = {
  initial?: Partial<Address>;
  mode: "create" | "edit";
  onSubmit: (values: AddressFormValues) => void;
  onCancel: () => void;
  submitLabel?: string;
};

export function AddressForm({ initial, mode, onSubmit, onCancel, submitLabel }: Props) {
  const form = useForm<AddressFormValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      label: (initial?.label as AddressFormValues["label"]) || "HOME",
      line1: initial?.line1 || "",
      line2: initial?.line2 || "",
      city: initial?.city || "",
      state: initial?.state || "",
      postalCode: initial?.postalCode || "",
      contactPhone: initial?.contactPhone || "",
      isDefault: Boolean(initial?.isDefault),
    },
  });

  const { register, handleSubmit, formState: { errors } } = form;

  return (
    <form className="space-y-3" onSubmit={handleSubmit(onSubmit)} noValidate>
      <div className="grid gap-3 sm:grid-cols-2">
        <div className="space-y-1.5">
          <Label htmlFor="addr-label">Label</Label>
          <select id="addr-label" className="h-9 w-full rounded-md border border-input bg-transparent px-3 text-sm" {...register("label")}>
            <option value="HOME">Home</option>
            <option value="WORK">Work</option>
            <option value="OTHER">Other</option>
          </select>
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="addr-phone">Contact phone (optional)</Label>
          <Input id="addr-phone" placeholder="9876543210" {...register("contactPhone")} />
          {errors.contactPhone && <p className="text-xs text-destructive">{errors.contactPhone.message}</p>}
        </div>
      </div>
      <div className="space-y-1.5">
        <Label htmlFor="addr-line1">Address line 1</Label>
        <Input id="addr-line1" placeholder="House / flat / street" {...register("line1")} />
        {errors.line1 && <p className="text-xs text-destructive">{errors.line1.message}</p>}
      </div>
      <div className="space-y-1.5">
        <Label htmlFor="addr-line2">Address line 2 (optional)</Label>
        <Input id="addr-line2" placeholder="Area / landmark" {...register("line2")} />
        {errors.line2 && <p className="text-xs text-destructive">{errors.line2.message}</p>}
      </div>
      <div className="grid gap-3 sm:grid-cols-3">
        <div className="space-y-1.5">
          <Label htmlFor="addr-city">City</Label>
          <Input id="addr-city" placeholder="Bengaluru" {...register("city")} />
          {errors.city && <p className="text-xs text-destructive">{errors.city.message}</p>}
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="addr-state">State (optional)</Label>
          <Input id="addr-state" placeholder="Karnataka" {...register("state")} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="addr-postal">Postal code (optional)</Label>
          <Input id="addr-postal" placeholder="560001" inputMode="numeric" {...register("postalCode")} />
          {errors.postalCode && <p className="text-xs text-destructive">{errors.postalCode.message}</p>}
        </div>
      </div>
      {mode === "create" && (
        <label className="flex items-center gap-2 text-sm text-muted-foreground">
          <input type="checkbox" className="rounded border-input" {...register("isDefault")} />
          Set as default address
        </label>
      )}
      <div className="flex flex-wrap gap-2 pt-1">
        <Button type="submit" className="bg-[#7C3AED] hover:bg-[#6D28D9]">{submitLabel ?? (mode === "create" ? "Ask Genie to save address" : "Ask Genie to update address")}</Button>
        <Button type="button" variant="outline" onClick={onCancel}>Cancel</Button>
      </div>
      <p className="text-xs text-muted-foreground">Genie will ask for explicit confirmation before making any address change.</p>
    </form>
  );
}
