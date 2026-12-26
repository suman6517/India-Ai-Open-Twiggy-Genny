import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useForm, useWatch } from "react-hook-form";
import { z } from "zod";
import { zodResolver } from "@hookform/resolvers/zod";
import { Loader2, MapPin, Wallet } from "lucide-react";
import { BrandMark } from "@/components/brand/BrandMark";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { createEvalSession } from "@/lib/api/auth";
import { ApiError } from "@/lib/api/client";
import { ROUTES } from "@/lib/constants";
import { useAuthStore } from "@/stores/auth-store";
import { cn } from "@/lib/utils";

const DIET_OPTIONS = ["Vegetarian", "Vegan", "Eggetarian", "Non-vegetarian", "No preference"] as const;
const ALLERGEN_OPTIONS = ["Nuts", "Dairy", "Gluten", "Eggs", "Soy", "Shellfish"] as const;

const schema = z.object({
  diet: z.string().min(1, "Please select a diet preference."),
  allergens: z.array(z.string()),
  city: z.string().trim().min(1, "City is required."),
  budget: z
    .number({ message: "Enter a valid budget." })
    .positive("Budget must be greater than 0.")
    .max(100000, "Budget seems too high."),
});

type FormValues = z.infer<typeof schema>;

export function EvalSessionPage() {
  const navigate = useNavigate();
  const setSession = useAuthStore((s) => s.setSession);
  const existingUser = useAuthStore((s) => s.session?.user ?? null);
  const [submitError, setSubmitError] = useState<string | null>(null);

  const form = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: { diet: "", allergens: [], city: "", budget: 300 },
  });

  const selectedDiet = useWatch({ control: form.control, name: "diet" });
  const selectedAllergens = useWatch({ control: form.control, name: "allergens" }) ?? [];

  const toggleAllergen = (allergen: string) => {
    const current = form.getValues("allergens");
    form.setValue(
      "allergens",
      current.includes(allergen) ? current.filter((a) => a !== allergen) : [...current, allergen],
      { shouldDirty: true, shouldValidate: true },
    );
  };

  const onSubmit = form.handleSubmit(async (values) => {
    setSubmitError(null);
    try {
      const result = await createEvalSession({
        diet: values.diet,
        allergens: values.allergens,
        city: values.city.trim(),
        budget: values.budget,
      });
      setSession({
        token: result.session_token,
        user: existingUser,
        sessionType: "evaluation",
        expiresIn: result.expires_in ?? null,
      });
      navigate(ROUTES.chat, { replace: true });
    } catch (err) {
      setSubmitError(
        err instanceof ApiError ? err.message : "Unable to save preferences. Please try again.",
      );
    }
  });

  return (
    <div className="ambient-glow flex min-h-screen items-center justify-center px-4 py-10">
      <div className="w-full max-w-2xl">
        <div className="mb-8 flex justify-center">
          <Link to={ROUTES.home} aria-label="Go to home">
            <BrandMark />
          </Link>
        </div>
        <Card className="border-border/70 bg-white/80 shadow-card backdrop-blur-sm">
          <CardHeader className="space-y-2 text-center">
            <p className="text-xs font-medium uppercase tracking-[0.16em] text-[#7C3AED]">Personalize Genie</p>
            <CardTitle className="font-display text-3xl">Your food preferences</CardTitle>
            <CardDescription className="mx-auto max-w-md text-[15px]">
              Help Genie recommend food that fits your taste, dietary needs, and budget.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <form onSubmit={onSubmit} className="space-y-6" noValidate>
              <div className="space-y-3">
                <Label>Diet type</Label>
                <div className="flex flex-wrap gap-2">
                  {DIET_OPTIONS.map((option) => (
                    <button
                      key={option}
                      type="button"
                      onClick={() => form.setValue("diet", option, { shouldDirty: true, shouldValidate: true })}
                      className={cn(
                        "rounded-full border px-4 py-2 text-sm transition-all",
                        selectedDiet === option
                          ? "border-[#C4B5FD] bg-[#F3ECFF] text-[#6D28D9] shadow-sm"
                          : "border-border bg-white/70 text-muted-foreground hover:border-[#D8C8F8] hover:text-foreground",
                      )}
                    >
                      {option}
                    </button>
                  ))}
                </div>
                {form.formState.errors.diet && <p className="text-xs text-destructive">{form.formState.errors.diet.message}</p>}
              </div>

              <div className="space-y-3">
                <div>
                  <Label>Allergies / ingredients to avoid</Label>
                  <p className="mt-1 text-xs text-muted-foreground">Select any that apply. Genie will use this to avoid unsafe suggestions.</p>
                </div>
                <div className="flex flex-wrap gap-2">
                  {ALLERGEN_OPTIONS.map((option) => {
                    const active = selectedAllergens.includes(option);
                    return (
                      <button
                        key={option}
                        type="button"
                        onClick={() => toggleAllergen(option)}
                        className={cn(
                          "rounded-full border px-4 py-2 text-sm transition-all",
                          active
                            ? "border-[#FBCFE8] bg-[#FFF1F7] text-[#BE185D] shadow-sm"
                            : "border-border bg-white/70 text-muted-foreground hover:border-[#E8D7EA] hover:text-foreground",
                        )}
                      >
                        {option}
                      </button>
                    );
                  })}
                </div>
              </div>

              <div className="grid gap-4 sm:grid-cols-2">
                <div className="space-y-2">
                  <Label htmlFor="city">City</Label>
                  <div className="relative">
                    <MapPin className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
                    <Input id="city" placeholder="e.g. Bangalore" className="pl-9" {...form.register("city")} />
                  </div>
                  {form.formState.errors.city && <p className="text-xs text-destructive">{form.formState.errors.city.message}</p>}
                </div>

                <div className="space-y-2">
                  <Label htmlFor="budget">Budget per person (₹)</Label>
                  <div className="relative">
                    <Wallet className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
                    <Input
                      id="budget"
                      type="number"
                      min={1}
                      step={50}
                      placeholder="300"
                      className="pl-9"
                      {...form.register("budget", { valueAsNumber: true })}
                    />
                  </div>
                  {form.formState.errors.budget && <p className="text-xs text-destructive">{form.formState.errors.budget.message}</p>}
                </div>
              </div>

              {submitError && (
                <div className="rounded-xl border border-[#F3D6D8] bg-[#FFF7F7] px-3 py-2.5 text-sm text-[#B83D48]">
                  {submitError}
                </div>
              )}

              <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
                <p className="text-xs text-muted-foreground">You can continue and refine preferences in chat later.</p>
                <Button type="submit" size="lg" variant="gradient" disabled={form.formState.isSubmitting} className="sm:min-w-[180px]">
                  {form.formState.isSubmitting ? <><Loader2 className="size-4 animate-spin" /> Saving...</> : "Continue to chat"}
                </Button>
              </div>
            </form>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
