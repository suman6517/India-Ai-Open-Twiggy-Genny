import { create } from "zustand";
import type { AuthSession, User } from "@/lib/types/auth";

type AuthState = {
  session: AuthSession | null;
  hasHydrated: boolean; // in-memory only; always true after init
  setSession: (session: AuthSession) => void;
  clearSession: () => void;
  setUser: (user: User | null) => void;
};

export const useAuthStore = create<AuthState>((set) => ({
  session: null,
  hasHydrated: true,
  setSession: (session) => set({ session }),
  clearSession: () => set({ session: null }),
  setUser: (user) =>
    set((state) => ({
      session: state.session ? { ...state.session, user } : state.session,
    })),
}));

export function getSessionToken(): string | null {
  return useAuthStore.getState().session?.token ?? null;
}
