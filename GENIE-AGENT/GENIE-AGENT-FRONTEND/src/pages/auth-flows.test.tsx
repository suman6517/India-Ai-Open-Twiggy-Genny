import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { EvalSessionPage } from "@/pages/EvalSessionPage";
import { LoginPage } from "@/pages/LoginPage";
import { RegisterPage } from "@/pages/RegisterPage";
import { useAuthStore } from "@/stores/auth-store";

const authApiMocks = vi.hoisted(() => ({
  register: vi.fn(),
  login: vi.fn(),
  createEvalSession: vi.fn(),
  logout: vi.fn(),
  getSession: vi.fn(),
}));

vi.mock("@/lib/api/auth", () => ({
  register: authApiMocks.register,
  login: authApiMocks.login,
  createEvalSession: authApiMocks.createEvalSession,
  logout: authApiMocks.logout,
  getSession: authApiMocks.getSession,
}));

function renderWithRoutes(initialEntry: string) {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <Routes>
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/eval" element={<EvalSessionPage />} />
        <Route path="/chat" element={<div>CHAT_PAGE</div>} />
        <Route path="/" element={<div>HOME_PAGE</div>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe("Auth flow separation", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    useAuthStore.setState({ session: null, hasHydrated: true });
  });

  it("normal registration creates a customer session and navigates to /chat (never calls eval)", async () => {
    const user = userEvent.setup();
    authApiMocks.register.mockResolvedValue({
      id: "u1",
      email: "maya@example.com",
      displayName: "Maya",
    });
    authApiMocks.login.mockResolvedValue({
      session_token: "customer-session-token",
      token_type: "Bearer",
      expires_in: 3600,
      user: { id: "u1", email: "maya@example.com", displayName: "Maya" },
    });

    renderWithRoutes("/register");

    await user.type(screen.getByLabelText(/full name/i), "Maya");
    await user.type(screen.getByLabelText(/^email$/i), "maya@example.com");
    await user.type(screen.getByLabelText(/^password$/i), "password123");
    await user.click(screen.getByRole("button", { name: /create account/i }));

    await screen.findByText("CHAT_PAGE");

    expect(authApiMocks.register).toHaveBeenCalledTimes(1);
    expect(authApiMocks.login).toHaveBeenCalledTimes(1);
    expect(authApiMocks.createEvalSession).not.toHaveBeenCalled();

    const session = useAuthStore.getState().session;
    expect(session?.token).toBe("customer-session-token");
    expect(session?.sessionType).toBe("customer");
    expect(session?.user?.email).toBe("maya@example.com");
  });

  it("normal login stores customer session and navigates to /chat", async () => {
    const user = userEvent.setup();
    authApiMocks.login.mockResolvedValue({
      session_token: "customer-session-token",
      token_type: "Bearer",
      expires_in: 3600,
      user: { id: "u2", email: "alex@example.com", displayName: "Alex" },
    });

    renderWithRoutes("/login");

    await user.type(screen.getByLabelText(/^email$/i), "alex@example.com");
    await user.type(screen.getByLabelText(/^password$/i), "password123");
    await user.click(screen.getByRole("button", { name: /sign in/i }));

    await screen.findByText("CHAT_PAGE");

    expect(authApiMocks.login).toHaveBeenCalledWith({
      email: "alex@example.com",
      password: "password123",
    });
    expect(authApiMocks.createEvalSession).not.toHaveBeenCalled();
    expect(useAuthStore.getState().session?.sessionType).toBe("customer");
  });

  it("evaluator flow calls /eval token API and stores evaluation session", async () => {
    const user = userEvent.setup();
    authApiMocks.createEvalSession.mockResolvedValue({
      session_token: "eval-session-token",
      token_type: "Bearer",
      expires_in: 1800,
      session_type: "evaluation",
    });

    renderWithRoutes("/eval");

    await user.click(screen.getByRole("button", { name: "Vegetarian" }));
    await user.click(screen.getByRole("button", { name: "Nuts" }));
    await user.type(screen.getByLabelText(/city/i), "Bangalore");
    await user.clear(screen.getByLabelText(/budget per person/i));
    await user.type(screen.getByLabelText(/budget per person/i), "300");
    await user.click(screen.getByRole("button", { name: /start evaluator session/i }));

    await screen.findByText("CHAT_PAGE");

    expect(authApiMocks.createEvalSession).toHaveBeenCalledTimes(1);
    expect(authApiMocks.createEvalSession).toHaveBeenCalledWith({
      diet: "Vegetarian",
      allergens: ["Nuts"],
      city: "Bangalore",
      budget: 300,
    });

    const session = useAuthStore.getState().session;
    expect(session?.token).toBe("eval-session-token");
    expect(session?.sessionType).toBe("evaluation");
  });

  it("does not silently overwrite an existing customer session on evaluator page", async () => {
    const user = userEvent.setup();
    useAuthStore.setState({
      session: {
        token: "customer-session-token",
        user: { email: "maya@example.com", displayName: "Maya" },
        sessionType: "customer",
        expiresIn: 3600,
      },
      hasHydrated: true,
    });

    renderWithRoutes("/eval");

    expect(screen.getByText(/you are signed in as a customer/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /start evaluator session/i })).toBeDisabled();
    expect(authApiMocks.createEvalSession).not.toHaveBeenCalled();

    // Explicit confirmation is required before evaluator session can replace customer session.
    await user.click(screen.getByRole("button", { name: /continue as evaluator/i }));
    expect(screen.getByRole("button", { name: /start evaluator session/i })).toBeEnabled();

    // Still no API call until user submits.
    expect(authApiMocks.createEvalSession).not.toHaveBeenCalled();
    expect(useAuthStore.getState().session?.sessionType).toBe("customer");
    expect(useAuthStore.getState().session?.token).toBe("customer-session-token");
  });
});
