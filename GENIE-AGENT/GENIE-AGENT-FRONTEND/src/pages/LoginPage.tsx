import { Link } from "react-router-dom";
import { UtensilsCrossed } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { APP_NAME } from "@/lib/constants";

export function LoginPage() {
  return (
    <div className="flex min-h-screen items-center justify-center bg-background px-4 py-10">
      <div className="w-full max-w-md">
        <div className="mb-8 flex items-center justify-center gap-3">
          <div className="flex size-10 items-center justify-center rounded-xl bg-primary text-primary-foreground shadow-sm">
            <UtensilsCrossed className="size-5" />
          </div>
          <span className="font-display text-2xl font-semibold tracking-tight">{APP_NAME}</span>
        </div>
        <Card className="border-border/80 bg-white/80">
          <CardHeader className="space-y-2">
            <CardTitle className="font-display text-2xl">Welcome back</CardTitle>
            <CardDescription>
              Sign in to continue your food conversations. Authentication will be connected in Milestone 3.
            </CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            <div className="rounded-xl border border-dashed border-border bg-secondary/40 p-4 text-sm text-muted-foreground">
              Login form coming in Milestone 3.
            </div>
            <div className="flex items-center justify-between gap-3 text-sm">
              <Link to="/register" className="text-primary hover:underline underline-offset-4">
                Create account
              </Link>
              <Button asChild variant="ghost" size="sm">
                <Link to="/">Back to chat</Link>
              </Button>
            </div>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
