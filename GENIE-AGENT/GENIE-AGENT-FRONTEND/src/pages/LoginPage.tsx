import { useState } from "react";
import { Link, Navigate, useLocation, useNavigate } from "react-router-dom";
import { useForm } from "react-hook-form";
import { z } from "zod";
import { zodResolver } from "@hookform/resolvers/zod";
import { Eye, EyeOff, Loader2 } from "lucide-react";
import { BrandMark } from "@/components/brand/BrandMark";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { login } from "@/lib/api/auth";
import { ApiError } from "@/lib/api/client";
import { ROUTES } from "@/lib/constants";
import { useAuthStore } from "@/stores/auth-store";

const schema = z.object({
  email: z.string().trim().email("Enter a valid email address."),
  password: z.string().min(1, "Password is required."),
});

type FormValues = z.infer<typeof schema>;

export function LoginPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const session = useAuthStore((s) => s.session);
  const setSession = useAuthStore((s) => s.setSession);
  const [showPassword, setShowPassword] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);

  const form = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: { email: "", password: "" },
  });

  if (session) return <Navigate to={ROUTES.chat} replace />;

  const onSubmit = form.handleSubmit(async (values) => {
    setSubmitError(null);
    try {
      const result = await login(values);
      setSession({
        token: result.session_token,
        user: result.user ?? null,
        sessionType: "customer",
        expiresIn: result.expires_in,
      });
      const from = (location.state as { from?: string } | null)?.from;
      navigate(from || ROUTES.chat, { replace: true });
    } catch (err) {
      setSubmitError(err instanceof ApiError ? err.message : "Unable to sign in. Please try again.");
    }
  });

  return (
    <div className="ambient-glow flex min-h-screen items-center justify-center px-4 py-10">
      <div className="w-full max-w-md">
        <div className="mb-8 flex justify-center">
          <Link to={ROUTES.home} aria-label="Go to home">
            <BrandMark />
          </Link>
        </div>
        <Card className="border-border/70 bg-white/80 shadow-card backdrop-blur-sm">
          <CardHeader className="space-y-2 text-center">
            <CardTitle className="font-display text-3xl">Welcome back</CardTitle>
            <CardDescription className="text-[15px]">
              Sign in to continue your food conversations with Genie.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <form onSubmit={onSubmit} className="space-y-4" noValidate>
              <div className="space-y-2">
                <Label htmlFor="email">Email</Label>
                <Input id="email" type="email" autoComplete="email" placeholder="you@example.com" {...form.register("email")} />
                {form.formState.errors.email && <p className="text-xs text-destructive">{form.formState.errors.email.message}</p>}
              </div>

              <div className="space-y-2">
                <Label htmlFor="password">Password</Label>
                <div className="relative">
                  <Input
                    id="password"
                    type={showPassword ? "text" : "password"}
                    autoComplete="current-password"
                    placeholder="Enter your password"
                    className="pr-10"
                    {...form.register("password")}
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((v) => !v)}
                    className="absolute right-3 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground"
                    aria-label={showPassword ? "Hide password" : "Show password"}
                  >
                    {showPassword ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
                  </button>
                </div>
                {form.formState.errors.password && <p className="text-xs text-destructive">{form.formState.errors.password.message}</p>}
              </div>

              {submitError && (
                <div className="rounded-xl border border-[#F3D6D8] bg-[#FFF7F7] px-3 py-2.5 text-sm text-[#B83D48]">
                  {submitError}
                </div>
              )}

              <Button type="submit" className="w-full" size="lg" variant="gradient" disabled={form.formState.isSubmitting}>
                {form.formState.isSubmitting ? <><Loader2 className="size-4 animate-spin" /> Signing in...</> : "Sign in"}
              </Button>
            </form>

            <p className="mt-6 text-center text-sm text-muted-foreground">
              New to Twiggy Genie?{" "}
              <Link to={ROUTES.register} className="font-medium text-primary hover:underline underline-offset-4">
                Create an account
              </Link>
            </p>
            <p className="mt-3 text-center text-xs text-muted-foreground">
              Competition evaluator?{" "}
              <Link to={ROUTES.eval} className="font-medium text-primary/90 hover:underline underline-offset-4">
                Use evaluator session
              </Link>
            </p>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
