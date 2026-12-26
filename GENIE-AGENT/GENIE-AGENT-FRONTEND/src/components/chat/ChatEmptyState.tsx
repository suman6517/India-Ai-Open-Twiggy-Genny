import { ArrowRight, Salad, ShoppingBag, Sparkles } from "lucide-react";
import { GenieMascot } from "@/components/brand/GenieMascot";
import { Card, CardContent } from "@/components/ui/card";
import { APP_NAME } from "@/lib/constants";

type ChatEmptyStateProps = {
  onSuggestionSelect: (prompt: string) => void;
};

const suggestions = [
  {
    icon: Salad,
    title: "Find something light",
    prompt: "Suggest healthy vegetarian lunch options under ₹300 near me.",
  },
  {
    icon: Sparkles,
    title: "Discover top picks",
    prompt: "What are the best-rated biryani places nearby right now?",
  },
  {
    icon: ShoppingBag,
    title: "Plan an order",
    prompt: "Help me order a high-protein dinner for two within my budget.",
  },
];

export function ChatEmptyState({ onSuggestionSelect }: ChatEmptyStateProps) {
  return (
    <div className="mx-auto flex w-full max-w-3xl flex-1 flex-col items-center justify-center px-4 py-10 text-center sm:px-6">
      <div className="mb-2">
        <GenieMascot size={180} className="mx-auto drop-shadow-sm" />
      </div>
      <div className="mb-4 inline-flex items-center gap-2 rounded-full border border-[#E6D9FF] bg-white/70 px-3 py-1 text-xs font-medium text-[#7C3AED] shadow-sm">
        <span className="size-1.5 rounded-full bg-primary" />
        AI food concierge
      </div>
      <h1 className="max-w-2xl font-display text-4xl font-semibold tracking-tight text-foreground sm:text-5xl">
        Good food, found with ease.
      </h1>
      <p className="mt-4 max-w-xl text-[15px] leading-7 text-muted-foreground sm:text-base">
        Hi, I’m {APP_NAME}. Tell me what you’re craving, your budget, or any dietary needs — I’ll help you discover the right food.
      </p>

      <div className="mt-10 grid w-full gap-3 text-left sm:grid-cols-3">
        {suggestions.map((suggestion) => {
          const Icon = suggestion.icon;
          return (
            <Card
              key={suggestion.title}
              className="group cursor-pointer border-border/80 bg-white/70 transition-all duration-200 hover:-translate-y-0.5 hover:border-[#D8C8F8] hover:shadow-card"
              onClick={() => onSuggestionSelect(suggestion.prompt)}
              role="button"
              tabIndex={0}
              onKeyDown={(event) => {
                if (event.key === "Enter" || event.key === " ") {
                  event.preventDefault();
                  onSuggestionSelect(suggestion.prompt);
                }
              }}
            >
              <CardContent className="p-4">
                <div className="flex items-start justify-between gap-3">
                  <div className="flex size-9 items-center justify-center rounded-xl bg-[#F3ECFF] text-[#7C3AED]">
                    <Icon className="size-4" />
                  </div>
                  <ArrowRight className="size-4 text-muted-foreground/50 transition-transform group-hover:translate-x-0.5 group-hover:text-[#7C3AED]" />
                </div>
                <p className="mt-4 text-sm font-medium text-foreground">{suggestion.title}</p>
                <p className="mt-1.5 text-sm leading-6 text-muted-foreground">{suggestion.prompt}</p>
              </CardContent>
            </Card>
          );
        })}
      </div>
    </div>
  );
}
