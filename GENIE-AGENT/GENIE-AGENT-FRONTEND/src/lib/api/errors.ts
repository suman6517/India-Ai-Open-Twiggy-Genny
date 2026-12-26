import { ApiError } from "@/lib/api/client";

export type FieldName = "displayName" | "email" | "phone" | "password";

const FIELD_ALIASES: Record<string, FieldName> = {
  displayname: "displayName",
  name: "displayName",
  email: "email",
  phone: "phone",
  phonenumber: "phone",
  mobile: "phone",
  password: "password",
};

function normalizeField(raw: unknown): FieldName | null {
  if (typeof raw !== "string") return null;
  const key = raw.toLowerCase().replace(/[^a-z]/g, "");
  return FIELD_ALIASES[key] ?? null;
}

function safeMessage(v: unknown): string | null {
  if (typeof v !== "string") return null;
  const msg = v.trim();
  if (!msg) return null;
  // Never surface likely internal/server leak details.
  if (/(sql|traceback|exception|stack|select\s+|insert\s+|update\s+|delete\s+|psycopg|supabase|postgres)/i.test(msg)) {
    return null;
  }
  return msg;
}

export function extractFieldErrors(err: unknown): Partial<Record<FieldName, string>> {
  const out: Partial<Record<FieldName, string>> = {};
  if (!(err instanceof ApiError)) return out;

  // FastAPI/Pydantic validation details: [{loc: ["body","field"], msg: "..."}]
  if (Array.isArray(err.details)) {
    for (const item of err.details) {
      if (!item || typeof item !== "object") continue;
      const rec = item as Record<string, unknown>;
      const loc = Array.isArray(rec.loc) ? rec.loc : [];
      const field = [...loc].reverse().map(normalizeField).find((x): x is FieldName => x !== null) ?? null;
      const msg = safeMessage(rec.msg);
      if (field && msg && !out[field]) out[field] = msg;
    }
  }

  // Generic structured object shape: {fieldErrors:{email:"..."}} or {email:"..."}
  if (err.details && typeof err.details === "object" && !Array.isArray(err.details)) {
    const rec = err.details as Record<string, unknown>;
    const container = rec.fieldErrors && typeof rec.fieldErrors === "object" ? (rec.fieldErrors as Record<string, unknown>) : rec;
    for (const [k, v] of Object.entries(container)) {
      const field = normalizeField(k);
      const msg = safeMessage(v);
      if (field && msg && !out[field]) out[field] = msg;
    }
  }

  // Heuristic mapping for common backend string messages.
  const m = err.message.toLowerCase();
  if (!out.email && (m.includes("email") && (m.includes("already") || m.includes("exists") || m.includes("registered") || m.includes("taken")))) {
    out.email = "This email is already registered.";
  }
  if (!out.phone && (m.includes("phone") && (m.includes("already") || m.includes("exists") || m.includes("registered") || m.includes("taken")))) {
    out.phone = "This phone number is already registered.";
  }

  return out;
}

export function getSafeErrorMessage(err: unknown, fallback: string): string {
  if (err instanceof ApiError) {
    // Prefer mapped field errors over generic banner; caller will decide.
    const msg = safeMessage(err.message);
    if (msg) return msg;
  }
  return fallback;
}
