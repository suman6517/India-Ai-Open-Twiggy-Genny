export type User = {
  id?: string | null;
  email?: string | null;
  displayName?: string | null;
  role?: string | null;
  status?: string | null;
  [key: string]: unknown;
};

export type RegisterRequest = {
  email: string;
  password: string;
  displayName: string;
  phone?: string;
};

export type RegisterResponse = {
  id?: string | null;
  email?: string | null;
  displayName?: string | null;
  role?: string | null;
  status?: string | null;
};

export type LoginRequest = {
  email: string;
  password: string;
};

export type LoginResponse = {
  session_token: string;
  token_type: string;
  expires_in: number;
  user?: User | null;
};

export type SessionInfoResponse = {
  authenticated: boolean;
  session_id?: string | null;
  user_id?: string | null;
  session_type?: string | null;
  user?: User | null;
};

export type EvalTokenRequest = {
  diet: string;
  allergens: string[];
  city: string;
  budget: number;
};

export type EvalSessionResponse = {
  token?: string;
  session_token?: string; // backward compat
  token_type: string;
  expires_in?: number | null;
  session_type: string;
};

export type AuthSession = {
  token: string;
  user: User | null;
  sessionType: "customer" | "evaluation" | "unknown";
  expiresIn?: number | null;
};
