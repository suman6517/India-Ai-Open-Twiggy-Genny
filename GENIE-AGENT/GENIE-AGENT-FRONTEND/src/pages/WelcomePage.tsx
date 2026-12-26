import { Link, Navigate } from "react-router-dom";
import { ArrowRight, MessageSquareHeart, ShieldCheck, Sparkles, UtensilsCrossed } from "lucide-react";
import { motion } from "framer-motion";
import { BrandMark } from "@/components/brand/BrandMark";
import { GenieMascot } from "@/components/brand/GenieMascot";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { ROUTES } from "@/lib/constants";
import { useAuthStore } from "@/stores/auth-store";

const features = [
  {
    icon: MessageSquareHeart,
    title: "Conversational ordering",
    description: "Discover restaurants and plan meals through a natural chat experience.",
  },
  {
    icon: UtensilsCrossed,
    title: "Personalized to you",
    description: "Preferences like diet, allergies, city, and budget shape every suggestion.",
  },
  {
    icon: ShieldCheck,
    title: "Safe by design",
    description: "Built to respect your preferences and keep your account session protected.",
  },
];

export function WelcomePage() {
  const session = useAuthStore((s) => s.session);
  if (session) {
    return <Navigate to={ROUTES.chat} replace />;
  }

  return (
    <div className="ambient-glow min-h-screen overflow-x-hidden">
      <header className="mx-auto flex w-full max-w-7xl items-center justify-between px-5 py-5 sm:px-8">
        <BrandMark />
        <div className="flex items-center gap-2">
          <Button asChild variant="ghost" size="sm">
            <Link to={ROUTES.login}>Log in</Link>
          </Button>
          <Button asChild size="sm" className="hidden sm:inline-flex">
            <Link to={ROUTES.register}>Get started</Link>
          </Button>
        </div>
      </header>

      <main className="mx-auto grid w-full max-w-7xl items-center gap-10 px-5 pb-16 pt-4 sm:px-8 lg:grid-cols-[1.05fr_0.95fr] lg:gap-6 lg:pb-24 lg:pt-10">
        <motion.div
          initial={{ opacity: 0, y: 16 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.45, ease: "easeOut" }}
          className="max-w-2xl"
        >
          <div className="inline-flex items-center gap-2 rounded-full border border-[#E6D9FF] bg-white/70 px-3 py-1 text-xs font-medium text-[#7C3AED] shadow-sm backdrop-blur-sm">
            <Sparkles className="size-3.5" />
            Your personal food companion
          </div>

          <h1 className="mt-6 font-display text-5xl font-semibold leading-[1.05] tracking-tight text-foreground sm:text-6xl">
            Your AI Food
            <span className="text-gradient-genie"> Concierge</span>
          </h1>

          <p className="mt-6 max-w-xl text-base leading-8 text-muted-foreground sm:text-lg">
            Meet Twiggy Genie — a warm, intelligent assistant that helps you discover great food,
            explore menus, and plan orders that fit your taste, diet, and budget.
          </p>

          <div className="mt-9 flex flex-col gap-3 sm:flex-row sm:items-center">
            <Button asChild size="lg" variant="gradient" className="h-12 px-7 text-[15px]">
              <Link to={ROUTES.register}>
                Get started
                <ArrowRight className="size-4" />
              </Link>
            </Button>
            <Button asChild size="lg" variant="outline" className="h-12 px-7 text-[15px]">
              <Link to={ROUTES.login}>I already have an account</Link>
            </Button>
          </div>

          <p className="mt-5 text-sm text-muted-foreground">
            No fake promises — just a smarter way to find food you’ll love.
          </p>
          <p className="mt-3 text-sm text-muted-foreground">
            Competition evaluator?{" "}
            <Link to={ROUTES.eval} className="font-medium text-primary hover:underline underline-offset-4">
              Start an evaluator session
            </Link>
          </p>
        </motion.div>

        <motion.div
          initial={{ opacity: 0, scale: 0.98, y: 10 }}
          animate={{ opacity: 1, scale: 1, y: 0 }}
          transition={{ duration: 0.55, ease: "easeOut", delay: 0.08 }}
          className="relative mx-auto w-full max-w-[560px]"
        >
          <div className="absolute -left-6 top-10 h-28 w-28 rounded-full bg-[#FBCFE8]/50 blur-2xl" />
          <div className="absolute -right-2 bottom-10 h-32 w-32 rounded-full bg-[#DDD6FE]/60 blur-2xl" />
          <div className="absolute left-16 top-0 h-24 w-24 rounded-full bg-[#FED7AA]/50 blur-2xl" />

          <div className="glass-panel relative rounded-[2rem] p-6 shadow-card sm:p-8">
            <div className="absolute right-5 top-5 rounded-full border border-[#ECDFFF] bg-white/80 px-3 py-1 text-[11px] font-medium text-[#7C3AED]">
              Always here to help
            </div>
            <div className="flex items-center justify-center py-4">
              <GenieMascot size={320} className="drop-shadow-sm" />
            </div>
            <div className="mx-auto grid max-w-md gap-3 sm:grid-cols-2">
              <div className="rounded-2xl border border-border/80 bg-white/80 p-3">
                <p className="text-[11px] font-medium uppercase tracking-[0.12em] text-muted-foreground">
                  Try asking
                </p>
                <p className="mt-1.5 text-sm leading-6 text-foreground">
                  “Find vegetarian lunch under ₹300 near me.”
                </p>
              </div>
              <div className="rounded-2xl border border-border/80 bg-white/80 p-3">
                <p className="text-[11px] font-medium uppercase tracking-[0.12em] text-muted-foreground">
                  Genie can
                </p>
                <p className="mt-1.5 text-sm leading-6 text-foreground">
                  Remember your preferences and guide your order.
                </p>
              </div>
            </div>
          </div>
        </motion.div>
      </main>

      <section className="mx-auto w-full max-w-7xl px-5 pb-16 sm:px-8">
        <div className="grid gap-4 md:grid-cols-3">
          {features.map((feature) => {
            const Icon = feature.icon;
            return (
              <Card key={feature.title} className="border-border/70 bg-white/65 backdrop-blur-sm">
                <CardContent className="p-5">
                  <div className="flex size-10 items-center justify-center rounded-xl bg-[#F3ECFF] text-[#7C3AED]">
                    <Icon className="size-5" />
                  </div>
                  <h2 className="mt-4 text-base font-semibold text-foreground">{feature.title}</h2>
                  <p className="mt-2 text-sm leading-6 text-muted-foreground">{feature.description}</p>
                </CardContent>
              </Card>
            );
          })}
        </div>
      </section>
    </div>
  );
}
