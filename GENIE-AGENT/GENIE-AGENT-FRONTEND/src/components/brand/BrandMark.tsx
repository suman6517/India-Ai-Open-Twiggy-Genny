import { Sparkles } from "lucide-react";
import { cn } from "@/lib/utils";
import { APP_NAME } from "@/lib/constants";

type BrandMarkProps = {
  className?: string;
  showName?: boolean;
  size?: "sm" | "md";
};

export function BrandMark({ className, showName = true, size = "md" }: BrandMarkProps) {
  return (
    <div className={cn("flex items-center gap-3", className)}>
      <div
        className={cn(
          "flex shrink-0 items-center justify-center rounded-2xl bg-gradient-to-br from-[#7C3AED] via-[#A855F7] to-[#EC4899] text-white shadow-[0_8px_20px_rgba(124,58,237,0.28)]",
          size === "sm" ? "size-9 rounded-xl" : "size-10",
        )}
      >
        <Sparkles className={size === "sm" ? "size-4" : "size-5"} />
      </div>
      {showName && (
        <span className={cn("font-display font-semibold tracking-tight text-foreground", size === "sm" ? "text-base" : "text-xl")}>
          {APP_NAME}
        </span>
      )}
    </div>
  );
}
