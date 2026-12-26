export const APP_NAME = "Twiggy Genie";
export const APP_TAGLINE = "Your AI food concierge";

export const API_BASE_URL = (import.meta.env.VITE_GENIE_API_BASE_URL ?? "").replace(/\/$/, "");

export const ROUTES = {
  home: "/",
  chat: "/chat",
  login: "/login",
  register: "/register",
  eval: "/eval",
} as const;
