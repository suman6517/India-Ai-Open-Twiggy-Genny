import { create } from "zustand";
import type { AuthSession, User } from "@/lib/types/auth";

const STORAGE_KEY = "genie_session_v1";

function loadPersistedSession(): AuthSession | null {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as AuthSession;
    if (!parsed || typeof parsed.token !== "string" || !parsed.token) return null;
    return { ...parsed, user: parsed.user ?? null };
  } catch {
    return null;
  }
}

function persistSession(session: AuthSession | null): void {
  try {
    if (!session) sessionStorage.removeItem(STORAGE_KEY);
    else sessionStorage.setItem(STORAGE_KEY, JSON.stringify(session));
  } catch {
    // ignore storage failures
  }
}

type AuthState = {
  session: AuthSession | null;
  hasHydrated: boolean;
  setSession: (session: AuthSession) => void;
  clearSession: () => void;
  setUser: (user: User | null) => void;
  markHydrated: () => void;
};

export const useAuthStore = create<AuthState>((set) => ({
  session: loadPersistedSession(),
  hasHydrated: false,
  setSession: (session) => {
    persistSession(session);
    set({ session });
  },
  clearSession: () => {
    persistSession(null);
    set({ session: null });
  },
  setUser: (user) =>
    set((state) => {
      const next = state.session ? { ...state.session, user } : state.session;
      persistSession(next);
      return { session: next };
    }),
  markHydrated: () => set({ hasHydrated: true }),
}));

export function getSessionToken(): string | null {
  return useAuthStore.getState().session?.token ?? null;
}
