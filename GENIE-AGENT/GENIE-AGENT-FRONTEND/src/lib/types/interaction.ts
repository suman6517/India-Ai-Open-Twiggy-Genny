export type InteractionOption = {
  id: string;
  label: string;
  value?: string | null;
  description?: string | null;
  entity_id?: string | null;
  metadata?: Record<string, unknown>;
};

export type InteractionField = {
  name: string;
  label: string;
  type: "text" | "phone" | "postal_code" | "select" | "number";
  required?: boolean;
  value?: string | null;
  placeholder?: string | null;
  options?: InteractionOption[];
};

export type PendingInteraction = {
  interaction_id: string;
  kind: "clarification" | "single_select" | "multi_select" | "form" | "quantity_select" | "confirmation" | "text";
  prompt: string;
  options?: InteractionOption[];
  fields?: InteractionField[];
  pending_action?: Record<string, unknown> | null;
  context?: Record<string, unknown>;
  allow_text_input?: boolean;
  expires_at?: string | null;
};

export type InteractionSubmission = {
  interaction_id: string;
  selected_option_id?: string | null;
  selected_option_ids?: string[];
  form_values?: Record<string, string>;
  quantity?: number | null;
};
