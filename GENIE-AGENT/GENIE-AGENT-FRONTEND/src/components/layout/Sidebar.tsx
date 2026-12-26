import { LogOut, MessageSquarePlus, PanelLeftClose, PanelLeftOpen, Trash2 } from "lucide-react";
import { useState } from "react";
import { Avatar, AvatarFallback } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { cn } from "@/lib/utils";
import { APP_NAME, APP_TAGLINE } from "@/lib/constants";
import type { User } from "@/lib/types/auth";
import type { ConversationSummary } from "@/lib/types/chat";

type SidebarProps = {
  collapsed: boolean;
  onToggle: () => void;
  onNewChat: () => void;
  user?: User | null;
  conversations?: ConversationSummary[];
  activeConversationId?: string | null;
  onSelectConversation?: (id: string) => void;
  onDeleteConversation?: (id: string) => void;
  deletingConversationId?: string | null;
  isLoadingConversations?: boolean;
  onLogout?: () => void;
};

function initials(user?: User | null): string {
  const name = (user?.displayName || user?.email || "G").trim();
  const parts = name.split(/\s+/).filter(Boolean);
  const first = parts[0]?.[0] ?? "G";
  const second = parts[1]?.[0] ?? "";
  return (first + second).toUpperCase();
}

function conversationLabel(c: ConversationSummary): string {
  return c.title?.trim() || c.last_message_preview?.trim() || "New conversation";
}

export function Sidebar({
  collapsed,
  onToggle,
  onNewChat,
  user,
  conversations = [],
  activeConversationId,
  onSelectConversation,
  onDeleteConversation,
  deletingConversationId,
  isLoadingConversations,
  onLogout,
}: SidebarProps) {
  const [pendingDeleteId, setPendingDeleteId] = useState<string | null>(null);
  const displayName = user?.displayName || (user?.email ? user.email.split("@")[0] : "Guest");
  const displaySub = user?.email || "Sign in to save chats";

  return (
    <aside
      className={cn(
        "flex h-full flex-col border-r border-sidebar-border bg-sidebar/90 text-sidebar-foreground backdrop-blur-md transition-all duration-300",
        collapsed ? "w-[76px]" : "w-[292px]",
      )}
    >
      <div className="flex h-16 items-center justify-between gap-2 px-4">
        <div className="flex min-w-0 items-center gap-3">
          <div className="flex size-9 shrink-0 items-center justify-center rounded-xl bg-gradient-to-br from-[#7C3AED] via-[#A855F7] to-[#EC4899] text-white shadow-sm">
            <span className="text-sm font-semibold">G</span>
          </div>
          {!collapsed && (
            <div className="min-w-0">
              <p className="truncate font-display text-[17px] font-semibold leading-tight tracking-tight text-foreground">
                {APP_NAME}
              </p>
              <p className="truncate text-[11px] text-muted-foreground">{APP_TAGLINE}</p>
            </div>
          )}
        </div>
        <Button
          variant="ghost"
          size="icon-sm"
          onClick={onToggle}
          aria-label={collapsed ? "Expand sidebar" : "Collapse sidebar"}
          className="shrink-0 text-muted-foreground hover:text-foreground"
        >
          {collapsed ? <PanelLeftOpen className="size-4" /> : <PanelLeftClose className="size-4" />}
        </Button>
      </div>

      <div className="px-3 pb-3">
        <Button
          variant={collapsed ? "ghost" : "outline"}
          className={cn("w-full justify-start", collapsed && "justify-center px-0")}
          onClick={onNewChat}
          aria-label="New chat"
          title="New chat"
        >
          <MessageSquarePlus className="size-4" />
          {!collapsed && <span>New chat</span>}
        </Button>
      </div>

      <Separator className="bg-sidebar-border/80" />

      <div className="flex-1 overflow-y-auto px-3 py-3">
        {!collapsed && (
          <p className="px-2 pb-2 text-[11px] font-medium uppercase tracking-[0.14em] text-muted-foreground/90">
            Recent conversations
          </p>
        )}

        {isLoadingConversations && !collapsed && (
          <p className="px-2 py-2 text-xs text-muted-foreground">Loading conversations...</p>
        )}

        {!isLoadingConversations && conversations.length === 0 ? (
          !collapsed && (
            <p className="px-2 py-2 text-xs leading-relaxed text-muted-foreground/80">
              {user ? "No conversations yet. Start a new chat to begin." : "Conversation history will appear here after you sign in."}
            </p>
          )
        ) : (
          <div className="space-y-1">
            {conversations.map((conversation) => {
              const active = conversation.conversation_id === activeConversationId;
              const isPendingDelete = pendingDeleteId === conversation.conversation_id;
              const isDeleting = deletingConversationId === conversation.conversation_id;
              const label = conversationLabel(conversation);
              return (
                <div key={conversation.conversation_id} className="group relative">
                  <button
                    type="button"
                    onClick={() => onSelectConversation?.(conversation.conversation_id)}
                    className={cn(
                      "flex w-full items-center gap-3 rounded-xl px-3 py-2.5 pr-9 text-left text-sm transition-colors",
                      active
                        ? "bg-white/85 text-foreground shadow-[0_1px_2px_rgba(31,24,51,0.05)] ring-1 ring-[#DDD2F3]"
                        : "text-muted-foreground hover:bg-sidebar-accent hover:text-foreground",
                      collapsed && "justify-center px-0 pr-0",
                    )}
                    title={label}
                    aria-label={label}
                  >
                    <span className={cn("mt-0.5 size-1.5 shrink-0 rounded-full", active ? "bg-primary" : "bg-border")} />
                    {!collapsed && (
                      <span className="min-w-0 flex-1">
                        <span className="block truncate">{label}</span>
                        {conversation.last_message_preview && conversation.title && (
                          <span className="block truncate text-[11px] text-muted-foreground/80">
                            {conversation.last_message_preview}
                          </span>
                        )}
                      </span>
                    )}
                  </button>

                  {!collapsed && onDeleteConversation && (
                    <div className="absolute right-1.5 top-1/2 -translate-y-1/2">
                      {isPendingDelete ? (
                        <div className="flex items-center gap-1 rounded-lg bg-white/95 p-1 shadow-sm ring-1 ring-border">
                          <button
                            type="button"
                            className="rounded px-1.5 py-0.5 text-[10px] font-medium text-[#B83D48] hover:bg-[#FFF1F2]"
                            onClick={() => {
                              onDeleteConversation(conversation.conversation_id);
                              setPendingDeleteId(null);
                            }}
                            disabled={isDeleting}
                            aria-label={`Confirm delete ${label}`}
                          >
                            {isDeleting ? "..." : "Delete"}
                          </button>
                          <button
                            type="button"
                            className="rounded px-1.5 py-0.5 text-[10px] text-muted-foreground hover:bg-secondary"
                            onClick={() => setPendingDeleteId(null)}
                            aria-label="Cancel delete"
                          >
                            Cancel
                          </button>
                        </div>
                      ) : (
                        <button
                          type="button"
                          className="rounded-md p-1.5 text-muted-foreground/0 opacity-0 transition-all hover:bg-[#FFF1F2] hover:text-[#B83D48] group-hover:text-muted-foreground/70 group-hover:opacity-100 focus-visible:opacity-100"
                          onClick={(e) => {
                            e.stopPropagation();
                            setPendingDeleteId(conversation.conversation_id);
                          }}
                          aria-label={`Delete ${label}`}
                          title="Delete conversation"
                        >
                          <Trash2 className="size-3.5" />
                        </button>
                      )}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </div>

      <div className="border-t border-sidebar-border/80 p-3">
        <div className={cn("flex items-center gap-3 rounded-xl px-2 py-2", collapsed && "justify-center px-0")}>
          <Avatar className="size-9 border border-[#E6DAF5]">
            <AvatarFallback>{initials(user)}</AvatarFallback>
          </Avatar>
          {!collapsed && (
            <>
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm font-medium text-foreground">{displayName}</p>
                <p className="truncate text-xs text-muted-foreground">{displaySub}</p>
              </div>
              {user && onLogout && (
                <Button variant="ghost" size="icon-sm" onClick={onLogout} aria-label="Log out" title="Log out" className="text-muted-foreground hover:text-foreground">
                  <LogOut className="size-4" />
                </Button>
              )}
            </>
          )}
        </div>
        {collapsed && user && onLogout && (
          <div className="mt-2 flex justify-center">
            <Button variant="ghost" size="icon-sm" onClick={onLogout} aria-label="Log out" title="Log out">
              <LogOut className="size-4" />
            </Button>
          </div>
        )}
      </div>
    </aside>
  );
}
