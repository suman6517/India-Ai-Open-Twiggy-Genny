export type AddressLabel = "HOME" | "WORK" | "OTHER" | string;

export type Address = {
  id: string;
  label?: string | null;
  line1?: string | null;
  line2?: string | null;
  city?: string | null;
  state?: string | null;
  postalCode?: string | null;
  contactPhone?: string | null;
  isDefault?: boolean | null;
};
