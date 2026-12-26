import { useState } from "react";
import { Menu } from "lucide-react";
import { useNavigate } from "react-router-dom";
import { BrandMark } from "@/components/brand/BrandMark";
import { Button } from "@/components/ui/button";
import { Sidebar } from "@/components/layout/Sidebar";
import { ROUTES } from "@/lib/constants";
import { logout as logoutApi } from "@/lib/api/auth";
import { useAuthStore } from "@/stores/auth-store";
import { cn } from "@/lib/utils";
import type { ConversationSummary } from "@/lib/types/chat";

type AppShellProps = {
  children: React.ReactNode;
  onNewChat?: () => void;
  conversations?: ConversationSummary[];
  activeConversationId?: string | null;
  onSelectConversation?: (id: string) => void;
  onDeleteConversation?: (id: string) => void;
  deletingConversationId?: string | null;
  isLoadingConversations?: boolean;
};

export function AppShell({
  children,
  onNewChat,
  conversations,
  activeConversationId,
  onSelectConversation,
  onDeleteConversation,
  deletingConversationId,
  isLoadingConversations,
}: AppShellProps) {
  const [collapsed, setCollapsed] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);
  const navigate = useNavigate();
  const session = useAuthStore((s) => s.session);
  const clearSession = useAuthStore((s) => s.clearSession);

  const handleNewChat = () => {
    onNewChat?.();
    setMobileOpen(false);
  };

  const handleSelectConversation = (id: string) => {
    onSelectConversation?.(id);
    setMobileOpen(false);
  };

  const handleLogout = async () => {
    const token = session?.token;
    clearSession();
    setMobileOpen(false);
    if (token) {
      try {
        await logoutApi(token);
      } catch {
        // Local session is already cleared; ignore network/logout errors.
      }
    }
    navigate(ROUTES.home, { replace: true });
  };

  return (
    <div className="flex h-screen overflow-hidden bg-background text-foreground">
      <div className="hidden md:block">
        <Sidebar
          collapsed={collapsed}
          onToggle={() => setCollapsed((value) => !value)}
          onNewChat={handleNewChat}
          user={session?.user}
          conversations={conversations}
          activeConversationId={activeConversationId}
          onSelectConversation={handleSelectConversation}
          onDeleteConversation={onDeleteConversation}
          deletingConversationId={deletingConversationId}
          isLoadingConversations={isLoadingConversations}
          onLogout={session ? handleLogout : undefined}
        />
      </div>

      <div className={cn("fixed inset-0 z-40 md:hidden", mobileOpen ? "" : "pointer-events-none")}>
        <button
          type="button"
          aria-label="Close sidebar"
          className={cn(
            "absolute inset-0 bg-[#1F1833]/20 backdrop-blur-[2px] transition-opacity",
            mobileOpen ? "opacity-100" : "opacity-0",
          )}
          onClick={() => setMobileOpen(false)}
        />
        <div
          className={cn(
            "absolute inset-y-0 left-0 transition-transform duration-300",
            mobileOpen ? "translate-x-0" : "-translate-x-full",
          )}
        >
          <Sidebar
            collapsed={false}
            onToggle={() => setMobileOpen(false)}
            onNewChat={handleNewChat}
            user={session?.user}
            conversations={conversations}
            activeConversationId={activeConversationId}
            onSelectConversation={handleSelectConversation}
            onDeleteConversation={onDeleteConversation}
            deletingConversationId={deletingConversationId}
            isLoadingConversations={isLoadingConversations}
            onLogout={session ? handleLogout : undefined}
          />
        </div>
      </div>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex h-14 items-center justify-between border-b border-border/70 bg-background/85 px-4 backdrop-blur-sm md:hidden">
          <div className="flex items-center gap-3">
            <Button variant="ghost" size="icon-sm" aria-label="Open menu" onClick={() => setMobileOpen(true)}>
              <Menu className="size-5" />
            </Button>
            <BrandMark size="sm" />
          </div>
          <Button variant="outline" size="sm" onClick={handleNewChat}>
            New chat
          </Button>
        </header>

        <main className="flex min-h-0 flex-1 flex-col">{children}</main>
      </div>
    </div>
  );
}
