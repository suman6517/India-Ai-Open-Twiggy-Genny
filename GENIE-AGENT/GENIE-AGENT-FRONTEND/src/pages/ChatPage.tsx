import { useState } from "react";
import { ChatComposer } from "@/components/chat/ChatComposer";
import { ChatEmptyState } from "@/components/chat/ChatEmptyState";
import { AppShell } from "@/components/layout/AppShell";

type LocalMessage = {
  id: string;
  role: "user" | "assistant";
  content: string;
};

const STARTER_ASSISTANT_MESSAGE =
  "I’m ready to help you find great food. Sign-in and backend chat integration will be connected in the next milestones.";

export function ChatPage() {
  const [draft, setDraft] = useState("");
  const [messages, setMessages] = useState<LocalMessage[]>([]);

  const handleNewChat = () => {
    setMessages([]);
    setDraft("");
  };

  const handleSend = () => {
    const trimmed = draft.trim();
    if (!trimmed) return;

    const userMessage: LocalMessage = {
      id: `user-${Date.now()}`,
      role: "user",
      content: trimmed,
    };
    const assistantMessage: LocalMessage = {
      id: `assistant-${Date.now()}`,
      role: "assistant",
      content: STARTER_ASSISTANT_MESSAGE,
    };

    setMessages((prev) => [...prev, userMessage, assistantMessage]);
    setDraft("");
  };

  return (
    <AppShell onNewChat={handleNewChat}>
      <div className="flex min-h-0 flex-1 flex-col">
        {messages.length === 0 ? (
          <ChatEmptyState onSuggestionSelect={setDraft} />
        ) : (
          <div className="flex-1 overflow-y-auto px-4 py-6 sm:px-6">
            <div className="mx-auto flex w-full max-w-3xl flex-col gap-6">
              {messages.map((message) => (
                <div
                  key={message.id}
                  className={message.role === "user" ? "flex justify-end" : "flex justify-start"}
                >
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
                    <p className="whitespace-pre-wrap">{message.content}</p>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}

        <ChatComposer
          value={draft}
          onChange={setDraft}
          onSend={handleSend}
          isSending={false}
        />
      </div>
    </AppShell>
  );
}
