import { useState } from "react";
import { Link, Navigate, useNavigate } from "react-router-dom";
import { useForm } from "react-hook-form";
import { z } from "zod";
import { zodResolver } from "@hookform/resolvers/zod";
import { Eye, EyeOff, Loader2 } from "lucide-react";
import { BrandMark } from "@/components/brand/BrandMark";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { login, register as registerApi } from "@/lib/api/auth";
import { ApiError } from "@/lib/api/client";
import { extractFieldErrors, getSafeErrorMessage } from "@/lib/api/errors";
import { ROUTES } from "@/lib/constants";
import { useAuthStore } from "@/stores/auth-store";

const passwordSchema = z
  .string()
  .min(8, "Password must be at least 8 characters.")
  .max(72, "Password must be at most 72 characters.")
  .refine((v) => /[a-z]/.test(v), "Password must contain at least one lowercase letter.")
  .refine((v) => /[A-Z]/.test(v), "Password must contain at least one uppercase letter.")
  .refine((v) => /[0-9]/.test(v), "Password must contain at least one number.")
  .refine((v) => /[^A-Za-z0-9]/.test(v), "Password must contain at least one special character.");

const schema = z.object({
  displayName: z.string().trim().min(1, "Full name is required.").max(100, "Name is too long."),
  email: z.string().trim().min(1, "Email is required.").email("Enter a valid email address."),
  phone: z
    .string()
    .trim()
    .optional()
    .refine((v) => !v || /^[0-9+\-\s()]{7,20}$/.test(v), "Enter a valid phone number."),
  password: passwordSchema,
});

type FormValues = z.infer<typeof schema>;

export function RegisterPage() {
  const navigate = useNavigate();
  const session = useAuthStore((s) => s.session);
  const setSession = useAuthStore((s) => s.setSession);
  const [showPassword, setShowPassword] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);

  const form = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: { displayName: "", email: "", phone: "", password: "" },
  });

  if (session) return <Navigate to={ROUTES.chat} replace />;

  const clearFieldError = (field: keyof FormValues) => {
    if (form.formState.errors[field]) form.clearErrors(field);
    if (submitError) setSubmitError(null);
  };

  const onSubmit = form.handleSubmit(async (values) => {
    setSubmitError(null);
    try {
      const phone = values.phone?.trim() || undefined;
      await registerApi({
        email: values.email.trim(),
        password: values.password,
        displayName: values.displayName.trim(),
        ...(phone ? { phone } : {}),
      });
      // Auto-login for a smooth flow, then continue to chat.
      const result = await login({ email: values.email.trim(), password: values.password });
      setSession({
        token: result.session_token,
        user: result.user ?? { email: values.email.trim(), displayName: values.displayName.trim() },
        sessionType: "customer",
        expiresIn: result.expires_in,
      });
      navigate(ROUTES.chat, { replace: true });
    } catch (err) {
      const fieldErrors = extractFieldErrors(err);
      const entries = Object.entries(fieldErrors) as Array<[keyof FormValues, string]>;
      if (entries.length > 0) {
        for (const [field, message] of entries) form.setError(field, { type: "server", message });
        // keep a general message only when there is no field mapping
        return;
      }

      const fallback = "Unable to create your account. Please try again.";
      if (err instanceof ApiError) {
        // Avoid leaking internal details; show safe backend message when meaningful.
        const safe = getSafeErrorMessage(err, fallback);
        // If it was a validation error but unmappable, show generic safe message.
        setSubmitError(err.code === "validation_error" ? "Please check your details and try again." : safe);
      } else {
        setSubmitError(fallback);
      }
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
            <CardTitle className="font-display text-3xl">Create your account</CardTitle>
            <CardDescription className="text-[15px]">
              Join Twiggy Genie for food recommendations tailored to your taste.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <form onSubmit={onSubmit} className="space-y-4" noValidate>
              <div className="space-y-2">
                <Label htmlFor="displayName">Full name</Label>
                <Input id="displayName" autoComplete="name" placeholder="Your name" {...form.register("displayName", { onChange: () => clearFieldError("displayName") })} />
                {form.formState.errors.displayName && <p className="text-xs text-destructive">{form.formState.errors.displayName.message}</p>}
              </div>

              <div className="space-y-2">
                <Label htmlFor="email">Email</Label>
                <Input id="email" type="email" autoComplete="email" placeholder="you@example.com" {...form.register("email", { onChange: () => clearFieldError("email") })} />
                {form.formState.errors.email && <p className="text-xs text-destructive">{form.formState.errors.email.message}</p>}
              </div>

              <div className="space-y-2">
                <Label htmlFor="phone">Phone <span className="font-normal text-muted-foreground">(optional)</span></Label>
                <Input id="phone" type="tel" autoComplete="tel" placeholder="+91 98765 43210" {...form.register("phone", { onChange: () => clearFieldError("phone") })} />
                {form.formState.errors.phone && <p className="text-xs text-destructive">{form.formState.errors.phone.message}</p>}
              </div>

              <div className="space-y-2">
                <Label htmlFor="password">Password</Label>
                <div className="relative">
                  <Input
                    id="password"
                    type={showPassword ? "text" : "password"}
                    autoComplete="new-password"
                    placeholder="At least 8 characters"
                    className="pr-10"
                    {...form.register("password", { onChange: () => clearFieldError("password") })}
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
                {form.formState.isSubmitting ? <><Loader2 className="size-4 animate-spin" /> Creating account...</> : "Create account"}
              </Button>
            </form>

            <p className="mt-6 text-center text-sm text-muted-foreground">
              Already have an account?{" "}
              <Link to={ROUTES.login} className="font-medium text-primary hover:underline underline-offset-4">
                Sign in
              </Link>
            </p>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
