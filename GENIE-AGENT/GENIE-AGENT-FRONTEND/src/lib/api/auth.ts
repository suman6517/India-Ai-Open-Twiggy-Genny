import { apiRequest } from "@/lib/api/client";
import type {
  EvalSessionResponse,
  EvalTokenRequest,
  LoginRequest,
  LoginResponse,
  RegisterRequest,
  RegisterResponse,
  SessionInfoResponse,
} from "@/lib/types/auth";

export function register(payload: RegisterRequest): Promise<RegisterResponse> {
  return apiRequest<RegisterResponse>("/api/v1/auth/register", {
    method: "POST",
    body: payload,
  });
}

export function login(payload: LoginRequest): Promise<LoginResponse> {
  return apiRequest<LoginResponse>("/api/v1/auth/login", {
    method: "POST",
    body: payload,
  });
}

export function logout(token: string): Promise<{ success: boolean; message: string }> {
  return apiRequest<{ success: boolean; message: string }>("/api/v1/auth/logout", {
    method: "POST",
    token,
    body: {},
  });
}

export function getSession(token: string): Promise<SessionInfoResponse> {
  return apiRequest<SessionInfoResponse>("/api/v1/auth/session", {
    method: "GET",
    token,
  });
}

export function createEvalSession(payload: EvalTokenRequest): Promise<EvalSessionResponse> {
  // Backend exposes /api/eval/token (and /api/eval/session alias). Use token endpoint.
  return apiRequest<EvalSessionResponse>("/api/eval/token", {
    method: "POST",
    body: payload,
  });
}
