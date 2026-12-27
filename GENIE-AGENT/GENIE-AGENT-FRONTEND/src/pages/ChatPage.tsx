import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQueryClient } from "@tanstack/react-query";
import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { AlertCircle, Loader2 } from "lucide-react";
import { ChatComposer } from "@/components/chat/ChatComposer";
import { ChatEmptyState } from "@/components/chat/ChatEmptyState";
import { AppShell } from "@/components/layout/AppShell";
import { Button } from "@/components/ui/button";
import { sendChatMessage } from "@/lib/api/chat";
import { getSession } from "@/lib/api/auth";
import { ApiError } from "@/lib/api/client";
import { ROUTES } from "@/lib/constants";
import { useAuthStore } from "@/stores/auth-store";
import { chatKeys, useConversationQuery, useConversationsQuery, useDeleteConversationMutation } from "@/features/chat/useConversations";
import { ChatRichContent } from "@/components/chat/ChatRichContent";
import type { ConversationMessage } from "@/lib/types/chat";
import type { InteractionSubmission, PendingInteraction } from "@/lib/types/interaction";
import { InteractionRenderer } from "@/components/chat/InteractionRenderer";
import type { InteractionSubmitPayload } from "@/components/chat/InteractionRenderer";

type UiMessage = {
  id: string;
  role: "user" | "assistant";
  content: string;
  pending?: boolean;
  structuredBlocks?: unknown;
  interaction?: PendingInteraction | null;
};

function toUiMessages(messages: ConversationMessage[]): UiMessage[] {
  return messages
    .filter((m) => m.role === "user" || m.role === "assistant")
    .map((m, index) => {
      const maybe = m as ConversationMessage & { structured_blocks?: unknown; structuredBlocks?: unknown; interaction?: PendingInteraction | null };
      return {
        id: `${m.role}-${m.created_at ?? index}-${index}`,
        role: m.role as "user" | "assistant",
        content: m.content,
        structuredBlocks: maybe.structured_blocks ?? maybe.structuredBlocks,
        interaction: maybe.interaction ?? null,
      };
    });
}

const ACTIVE_CONVERSATION_KEY = "genie_active_conversation_id";

function activeConversationStorageKey(token: string | null | undefined): string {
  // Scope by token to avoid cross-session/test leakage.
  const suffix = token ? encodeURIComponent(token.slice(-24)) : "anon";
  return `${ACTIVE_CONVERSATION_KEY}:${suffix}`;
}

function readStoredActiveConversationId(token: string | null | undefined): string | null {
  try {
    const v = sessionStorage.getItem(activeConversationStorageKey(token));
    return v && v.trim() ? v : null;
  } catch {
    return null;
  }
}

function storeActiveConversationId(token: string | null | undefined, id: string | null) {
  try {
    const key = activeConversationStorageKey(token);
    if (id) sessionStorage.setItem(key, id);
    else sessionStorage.removeItem(key);
  } catch {
    // ignore storage errors
  }
}

export function ChatPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const session = useAuthStore((s) => s.session);
  const clearSession = useAuthStore((s) => s.clearSession);
  const token = session?.token ?? null;

  const [activeConversationId, setActiveConversationId] = useState<string | null>(null);
  const restoreAttemptedRef = useRef(false);
  const [draft, setDraft] = useState("");
  const [messages, setMessages] = useState<UiMessage[]>([]);
  const [isSending, setIsSending] = useState(false);
  const [sendError, setSendError] = useState<string | null>(null);
  const [lastFailedMessage, setLastFailedMessage] = useState<string | null>(null);
  const [lastFailedInteraction, setLastFailedInteraction] = useState<InteractionSubmission | null>(null);
  const [submittedInteractionIds, setSubmittedInteractionIds] = useState<Record<string, true>>({});

  const messagesEndRef = useRef<HTMLDivElement | null>(null);
  const activeConversationIdRef = useRef<string | null>(null);
  const hydratedConversationIdRef = useRef<string | null>(null);

  useEffect(() => {
    activeConversationIdRef.current = activeConversationId;
    if (restoreAttemptedRef.current || activeConversationId !== null) {
      storeActiveConversationId(token, activeConversationId);
    }
  }, [activeConversationId, token]);

  useEffect(() => {
    if (!token || restoreAttemptedRef.current) return;
    restoreAttemptedRef.current = true;
    const stored = readStoredActiveConversationId(token);
    if (stored) {
      setActiveConversationId((prev) => prev ?? stored);
    }
  }, [token]);

  const conversationsQuery = useConversationsQuery(token);
  const conversationQuery = useConversationQuery(token, activeConversationId);
  const deleteMutation = useDeleteConversationMutation(token);

  const handleAuthError = () => {
    storeActiveConversationId(token, null);
    clearSession();
    navigate(ROUTES.login, { replace: true });
  };

  useEffect(() => {
    if (!token) return;
    let cancelled = false;
    void getSession(token).catch((err) => {
      if (!cancelled && err instanceof ApiError && err.status === 401) {
        handleAuthError();
      }
    });
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [token]);

  useEffect(() => {
    const err = conversationsQuery.error;
    if (err instanceof ApiError && err.status === 401) handleAuthError();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [conversationsQuery.error]);

  useEffect(() => {
    const err = conversationQuery.error;
    if (err instanceof ApiError && err.status === 401) {
      handleAuthError();
      return;
    }
    if (err instanceof ApiError && err.status === 404) {
      /* eslint-disable react-hooks/set-state-in-effect -- respond to query error by resetting invalid conversation state */
      setSendError("This conversation could not be found. It may have been deleted.");
      setActiveConversationId(null);
      setMessages([]);
      /* eslint-enable react-hooks/set-state-in-effect */
      void queryClient.invalidateQueries({ queryKey: chatKeys.conversations(token) });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [conversationQuery.error]);

  useEffect(() => {
    if (!conversationQuery.data || !activeConversationId) return;
    // Only hydrate when switching to a conversation (prevents overwriting optimistic/send state).
    if (hydratedConversationIdRef.current === activeConversationId) return;
    const detailId = conversationQuery.data.conversation?.conversation_id ?? conversationQuery.data.conversation_id;
    if (detailId && String(detailId) !== activeConversationId) return;
    // eslint-disable-next-line react-hooks/set-state-in-effect -- one-time hydration when switching conversations
    setMessages(toUiMessages(conversationQuery.data.messages ?? []));
    hydratedConversationIdRef.current = activeConversationId;
  }, [conversationQuery.data, activeConversationId]);

  useEffect(() => {
    const el = messagesEndRef.current;
    if (el && typeof el.scrollIntoView === "function") {
      el.scrollIntoView({ behavior: "smooth", block: "end" });
    }
  }, [messages, isSending]);

  const conversations = useMemo(() => conversationsQuery.data ?? [], [conversationsQuery.data]);
  const activeConversation = useMemo(
    () => conversations.find((c) => c.conversation_id === activeConversationId) ?? null,
    [conversations, activeConversationId],
  );

  const handleNewChat = () => {
    setActiveConversationId(null);
    hydratedConversationIdRef.current = null;
    setMessages([]);
    setDraft("");
    setSendError(null);
    setLastFailedMessage(null);
    setLastFailedInteraction(null);
    setSubmittedInteractionIds({});
  };

  const handleSelectConversation = (id: string) => {
    if (id === activeConversationId) return;
    setSendError(null);
    setLastFailedMessage(null);
    setLastFailedInteraction(null);
    setSubmittedInteractionIds({});
    setDraft("");
    hydratedConversationIdRef.current = null;
    setActiveConversationId(id);
    // messages will be hydrated by conversationQuery effect
    setMessages([]);
  };

  const handleDeleteConversation = async (id: string) => {
    if (!token) return;
    try {
      await deleteMutation.mutateAsync(id);
      if (activeConversationIdRef.current === id) {
        handleNewChat();
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        handleAuthError();
        return;
      }
      setSendError(err instanceof ApiError ? err.message : "Could not delete the conversation.");
    }
  };

  const actuallySend = async (text: string, interactionResponse?: InteractionSubmission | null) => {
    if (!token) {
      handleAuthError();
      return;
    }
    const trimmed = text.trim();
    if (!trimmed || isSending) return;

    setSendError(null);
    setLastFailedMessage(null);
    setLastFailedInteraction(null);
    setIsSending(true);

    const userMessage: UiMessage = {
      id: `user-${Date.now()}`,
      role: "user",
      content: trimmed,
    };
    const pendingId = `assistant-pending-${Date.now()}`;
    setMessages((prev) => [...prev, userMessage, { id: pendingId, role: "assistant", content: "", pending: true }]);
    if (!interactionResponse) setDraft("");

    try {
      const result = await sendChatMessage(token, {
        message: trimmed,
        conversation_id: activeConversationId,
        ...(interactionResponse ? { interaction_response: interactionResponse } : {}),
      });

      const nextConversationId = String(result.conversation_id);
      // Prevent conversation-detail hydration from overwriting local optimistic messages.
      hydratedConversationIdRef.current = nextConversationId;
      if (!activeConversationId) {
        setActiveConversationId(nextConversationId);
      }

      setMessages((prev) =>
        prev.map((m) =>
          m.id === pendingId
            ? {
                ...m,
                id: `assistant-${Date.now()}`,
                content: result.response,
                pending: false,
                structuredBlocks: result.structured_blocks ?? undefined,
                interaction: result.interaction ?? null,
              }
            : m,
        ),
      );

      await queryClient.invalidateQueries({ queryKey: chatKeys.conversations(token) });
      if (activeConversationId || nextConversationId) {
        await queryClient.invalidateQueries({
          queryKey: chatKeys.conversation(token, activeConversationId ?? nextConversationId),
        });
      }
    } catch (err) {
      // Remove pending assistant bubble and keep the user message; allow retry.
      setMessages((prev) => prev.filter((m) => m.id !== pendingId));
      setLastFailedMessage(trimmed);
      setLastFailedInteraction(interactionResponse ?? null);
      if (interactionResponse?.interaction_id) {
        setSubmittedInteractionIds((prev) => {
          const next = { ...prev };
          delete next[interactionResponse.interaction_id];
          return next;
        });
      }
      if (err instanceof ApiError && err.status === 401) {
        handleAuthError();
        return;
      }
      if (err instanceof ApiError && err.status === 404) {
        setSendError("This conversation is no longer available. Start a new chat to continue.");
        setActiveConversationId(null);
      } else {
        setSendError(err instanceof ApiError ? err.message : "Could not send your message. Please try again.");
      }
    } finally {
      setIsSending(false);
    }
  };

  const handleSend = () => {
    void actuallySend(draft);
  };

  const handleComposeInstruction = (instruction: string) => {
    setDraft(instruction);
    requestAnimationFrame(() => {
      const el = document.querySelector<HTMLTextAreaElement>('textarea[aria-label="Message Genie"]');
      el?.focus();
    });
  };

  const handleSubmitInstruction = (instruction: string) => {
    if (isSending) return;
    void actuallySend(instruction);
  };

  const handleRetry = () => {
    if (lastFailedMessage) {
      void actuallySend(lastFailedMessage, lastFailedInteraction);
    }
  };

  const handleInteractionSubmit = (payload: InteractionSubmitPayload) => {
    if (isSending) return;
    const id = payload.interaction_response.interaction_id;
    if (submittedInteractionIds[id]) return;
    setSubmittedInteractionIds((prev) => ({ ...prev, [id]: true }));
    void actuallySend(payload.message, payload.interaction_response);
  };

  const isLoadingConversation = conversationQuery.isLoading && Boolean(activeConversationId);

  return (
    <AppShell
      onNewChat={handleNewChat}
      conversations={conversations}
      activeConversationId={activeConversationId}
      onSelectConversation={handleSelectConversation}
      onDeleteConversation={(id) => void handleDeleteConversation(id)}
      deletingConversationId={deleteMutation.isPending ? (deleteMutation.variables ?? null) : null}
      isLoadingConversations={conversationsQuery.isLoading}
    >
      <div className="flex min-h-0 flex-1 flex-col">
        {messages.length === 0 && !isLoadingConversation ? (
          <ChatEmptyState onSuggestionSelect={setDraft} />
        ) : (
          <div className="flex-1 overflow-y-auto px-4 py-6 sm:px-6">
            <div className="mx-auto flex w-full max-w-3xl flex-col gap-6">
              {activeConversation && (
                <div className="flex justify-center">
                  <p className="rounded-full border border-border/70 bg-white/70 px-3 py-1 text-[11px] text-muted-foreground">
                    {activeConversation.title || "Conversation"}
                  </p>
                </div>
              )}

              {isLoadingConversation && (
                <div className="flex items-center justify-center gap-2 py-10 text-sm text-muted-foreground">
                  <Loader2 className="size-4 animate-spin" />
                  Loading conversation...
                </div>
              )}

              {messages.map((message, idx) => {
                const isLatestAssistant = message.role === "assistant" && idx === messages.length - 1;
                return (
                <div key={message.id} className={message.role === "user" ? "flex justify-end" : "flex justify-start"}>
                  <div
                    className={
                      message.role === "user"
                        ? "max-w-[85%] rounded-2xl rounded-br-md bg-[#F1EBFA] px-4 py-3 text-[15px] leading-7 text-foreground"
                        : "max-w-[90%] rounded-2xl border border-border/70 bg-white/80 backdrop-blur-sm px-4 py-3 text-[15px] leading-7 text-foreground shadow-soft"
                    }
                  >
                    {message.role === "assistant" && (
                      <p className="mb-1 text-[11px] font-medium uppercase tracking-[0.14em] text-muted-foreground">
                        Genie
                      </p>
                    )}
                    {message.pending ? (
                      <div className="flex items-center gap-2 text-sm text-muted-foreground">
                        <Loader2 className="size-4 animate-spin" />
                        <span>Thinking...</span>
                      </div>
                    ) : message.role === "assistant" ? (
                      <>
                        {message.content.trim() && (
                          <div className="chat-markdown max-w-none">
                            <ReactMarkdown remarkPlugins={[remarkGfm]}>{message.content}</ReactMarkdown>
                          </div>
                        )}
                        <ChatRichContent blocks={message.structuredBlocks} onComposeInstruction={handleComposeInstruction} onSubmitInstruction={handleSubmitInstruction} token={token} />
                        {message.interaction && isLatestAssistant ? (
                          <InteractionRenderer
                            interaction={message.interaction}
                            disabled={isSending}
                            submitted={Boolean(submittedInteractionIds[message.interaction.interaction_id])}
                            onSubmit={handleInteractionSubmit}
                          />
                        ) : null}
                      </>
                    ) : (
                      <p className="whitespace-pre-wrap">{message.content}</p>
                    )}
                  </div>
                </div>
              );
              })}

              {sendError && (
                <div className="flex items-start gap-3 rounded-2xl border border-[#F3D6D8] bg-[#FFF7F7] px-4 py-3 text-sm text-[#9F3A45]">
                  <AlertCircle className="mt-0.5 size-4 shrink-0" />
                  <div className="min-w-0 flex-1">
                    <p>{sendError}</p>
                    {lastFailedMessage && (
                      <Button type="button" variant="outline" size="sm" className="mt-2" onClick={handleRetry} disabled={isSending}>
                        Retry
                      </Button>
                    )}
                  </div>
                </div>
              )}
              <div ref={messagesEndRef} />
            </div>
          </div>
        )}

        <ChatComposer
          value={draft}
          onChange={setDraft}
          onSend={handleSend}
          isSending={isSending}
          disabled={isLoadingConversation}
        />
      </div>
    </AppShell>
  );
}
