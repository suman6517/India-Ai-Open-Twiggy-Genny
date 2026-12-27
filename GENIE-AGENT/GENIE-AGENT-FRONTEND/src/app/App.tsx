import { useEffect } from "react";
import { RouterProvider } from "react-router-dom";
import { AppProviders } from "@/app/providers";
import { router } from "@/app/router";
import { getSession } from "@/lib/api/auth";
import { useAuthStore } from "@/stores/auth-store";

function AuthBootstrap() {
  const session = useAuthStore((s) => s.session);
  const setSession = useAuthStore((s) => s.setSession);
  const clearSession = useAuthStore((s) => s.clearSession);
  const markHydrated = useAuthStore((s) => s.markHydrated);
  const hasHydrated = useAuthStore((s) => s.hasHydrated);

  useEffect(() => {
    let cancelled = false;
    async function run() {
      if (!session?.token) {
        if (!cancelled) markHydrated();
        return;
      }
      try {
        const info = await getSession(session.token);
        if (cancelled) return;
        if (!info.authenticated) {
          clearSession();
        } else {
          setSession({
            ...session,
            sessionType: (info.session_type as "customer" | "evaluation" | "unknown") ?? session.sessionType,
            user: info.user ?? (info.user_id ? { id: info.user_id } : session.user ?? null),
          });
        }
      } catch {
        if (!cancelled) clearSession();
      } finally {
        if (!cancelled) markHydrated();
      }
    }
    void run();
    return () => {
      cancelled = true;
    };
    // only on mount
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // avoid flashing protected pages before session validation
  if (session?.token && !hasHydrated) return null;
  return <RouterProvider router={router} />;
}

export function App() {
  return (
    <AppProviders>
      <AuthBootstrap />
    </AppProviders>
  );
}
