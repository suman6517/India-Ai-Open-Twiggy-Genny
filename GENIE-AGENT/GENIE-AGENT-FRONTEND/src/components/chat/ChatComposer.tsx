import { useEffect, useRef } from "react";
import { ArrowUp } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";

type ChatComposerProps = {
  value: string;
  onChange: (value: string) => void;
  onSend: () => void;
  disabled?: boolean;
  isSending?: boolean;
};

export function ChatComposer({ value, onChange, onSend, disabled, isSending }: ChatComposerProps) {
  const textareaRef = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    const el = textareaRef.current;
    if (!el) return;
    el.style.height = "0px";
    el.style.height = `${Math.min(el.scrollHeight, 180)}px`;
  }, [value]);

  const canSend = value.trim().length > 0 && !disabled && !isSending;

  return (
    <div className="border-t border-border/70 bg-background/70 px-4 py-4 backdrop-blur-sm sm:px-6">
      <div className="mx-auto w-full max-w-3xl">
        <div className="rounded-2xl border border-border bg-white/80 backdrop-blur-md p-2 shadow-soft transition-shadow focus-within:shadow-card focus-within:ring-1 focus-within:ring-ring/25">
          <Textarea
            ref={textareaRef}
            value={value}
            onChange={(event) => onChange(event.target.value)}
            placeholder="Ask Genie for restaurants, dishes, or help with an order..."
            aria-label="Message Genie"
            className="min-h-[52px] max-h-[180px] border-0 bg-transparent px-2 py-2 shadow-none focus-visible:ring-0"
            rows={1}
            onKeyDown={(event) => {
              if (event.key === "Enter" && !event.shiftKey) {
                event.preventDefault();
                if (canSend) onSend();
              }
            }}
            disabled={disabled}
          />
          <div className="flex items-center justify-between gap-3 px-1 pb-1 pt-2">
            <p className="text-[11px] text-muted-foreground">
              <kbd className="rounded border border-border bg-secondary px-1 py-0.5 font-sans text-[10px]">Enter</kbd>{" "}
              to send,{" "}
              <kbd className="rounded border border-border bg-secondary px-1 py-0.5 font-sans text-[10px]">
                Shift + Enter
              </kbd>{" "}
              for a new line
            </p>
            <Button
              type="button"
              size="icon-sm"
              onClick={onSend}
              disabled={!canSend}
              aria-label="Send message"
              className="rounded-xl"
            >
              <ArrowUp className="size-4" />
            </Button>
          </div>
        </div>
        <p className="mt-2 text-center text-[11px] text-muted-foreground/80">
          Genie can make mistakes. Confirm important order details before placing an order.
        </p>
      </div>
    </div>
  );
}
