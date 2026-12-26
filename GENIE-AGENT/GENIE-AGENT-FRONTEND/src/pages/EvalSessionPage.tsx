import { Link } from "react-router-dom";
import { UtensilsCrossed } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { APP_NAME } from "@/lib/constants";

export function EvalSessionPage() {
  return (
    <div className="flex min-h-screen items-center justify-center bg-background px-4 py-10">
      <div className="w-full max-w-lg">
        <div className="mb-8 flex items-center justify-center gap-3">
          <div className="flex size-10 items-center justify-center rounded-xl bg-primary text-primary-foreground shadow-sm">
            <UtensilsCrossed className="size-5" />
          </div>
          <span className="font-display text-2xl font-semibold tracking-tight">{APP_NAME}</span>
        </div>
        <Card className="border-border/80 bg-white/80">
          <CardHeader className="space-y-2">
            <CardTitle className="font-display text-2xl">Start an evaluation session</CardTitle>
            <CardDescription>
              Set your preferences so Genie can personalize recommendations safely. This will be connected in Milestone 3.
            </CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            <div className="rounded-xl border border-dashed border-border bg-secondary/40 p-4 text-sm text-muted-foreground">
              Evaluation session form (diet, allergens, city, budget) coming in Milestone 3.
            </div>
            <Button asChild variant="ghost" size="sm">
              <Link to="/">Back to chat</Link>
            </Button>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
