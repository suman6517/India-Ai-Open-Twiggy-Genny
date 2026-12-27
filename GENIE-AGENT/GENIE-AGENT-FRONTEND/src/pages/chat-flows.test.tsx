import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ChatPage } from "@/pages/ChatPage";
import { useAuthStore } from "@/stores/auth-store";
import { ApiError } from "@/lib/api/client";

const chatApiMocks = vi.hoisted(() => ({
  sendChatMessage: vi.fn(),
  listConversations: vi.fn(),
  getConversation: vi.fn(),
  deleteConversation: vi.fn(),
}));

const authApiMocks = vi.hoisted(() => ({
  getSession: vi.fn(),
}));

vi.mock("@/lib/api/chat", () => ({
  sendChatMessage: chatApiMocks.sendChatMessage,
  listConversations: chatApiMocks.listConversations,
  getConversation: chatApiMocks.getConversation,
  deleteConversation: chatApiMocks.deleteConversation,
}));

vi.mock("@/lib/api/auth", () => ({
  getSession: authApiMocks.getSession,
  logout: vi.fn(),
  login: vi.fn(),
  register: vi.fn(),
  createEvalSession: vi.fn(),
}));

function renderChat() {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={["/chat"]}>
        <Routes>
          <Route path="/chat" element={<ChatPage />} />
          <Route path="/login" element={<div>LOGIN_PAGE</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const session = {
  token: "test-session-token",
  user: { email: "maya@example.com", displayName: "Maya" },
  sessionType: "customer" as const,
  expiresIn: 3600,
};

describe("Chat and conversations", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    useAuthStore.setState({ session, hasHydrated: true });
    authApiMocks.getSession.mockResolvedValue({ authenticated: true, session_id: "s1", user_id: "u1", session_type: "customer" });
    chatApiMocks.listConversations.mockResolvedValue([]);
    chatApiMocks.getConversation.mockResolvedValue({ conversation: null, messages: [] });
  });

  it("sends first chat message with bearer token and shows assistant response", async () => {
    const user = userEvent.setup();
    chatApiMocks.sendChatMessage.mockResolvedValue({
      conversation_id: "conv-1",
      response: "Here are vegetarian restaurants in Bengaluru.",
      status: "ok",
    });
    // after send, conversations refresh
    chatApiMocks.listConversations
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce([
        { conversation_id: "conv-1", title: "Veg restaurants", last_message_preview: "Here are vegetarian..." },
      ]);

    renderChat();

    const input = screen.getByLabelText(/message genie/i);
    await user.type(input, "Find vegetarian restaurants in Bengaluru");
    await user.click(screen.getByRole("button", { name: /send message/i }));

    await screen.findByText("Here are vegetarian restaurants in Bengaluru.");

    expect(chatApiMocks.sendChatMessage).toHaveBeenCalledWith(
      "test-session-token",
      { message: "Find vegetarian restaurants in Bengaluru", conversation_id: null },
    );
    expect(screen.getAllByText("Find vegetarian restaurants in Bengaluru").length).toBeGreaterThan(0);
  });

  it("continues an existing conversation using same conversation_id", async () => {
    const user = userEvent.setup();
    chatApiMocks.listConversations.mockResolvedValue([
      { conversation_id: "conv-1", title: "Veg restaurants", last_message_preview: "Hi" },
    ]);
    chatApiMocks.getConversation.mockResolvedValue({
      conversation: { conversation_id: "conv-1", title: "Veg restaurants" },
      messages: [
        { role: "user", content: "Hi", created_at: "2026-01-01T00:00:00Z" },
        { role: "assistant", content: "Hello!", created_at: "2026-01-01T00:00:01Z" },
      ],
    });
    chatApiMocks.sendChatMessage.mockResolvedValue({
      conversation_id: "conv-1",
      response: "More options coming up.",
      status: "ok",
    });

    renderChat();

    // open existing conversation
    const convButtons = await screen.findAllByRole("button", { name: "Veg restaurants" });
    await user.click(convButtons[0]);
    await screen.findByText("Hello!");

    await user.type(screen.getByLabelText(/message genie/i), "Show more");
    await user.click(screen.getByRole("button", { name: /send message/i }));

    await screen.findByText("More options coming up.");
    expect(chatApiMocks.sendChatMessage).toHaveBeenCalledWith(
      "test-session-token",
      { message: "Show more", conversation_id: "conv-1" },
    );
  });

  it("loads conversation history in sidebar", async () => {
    chatApiMocks.listConversations.mockResolvedValue([
      { conversation_id: "conv-1", title: "Paneer options", last_message_preview: "Try..." },
      { conversation_id: "conv-2", title: "Biryani", last_message_preview: "Spicy..." },
    ]);

    renderChat();

    expect((await screen.findAllByText("Paneer options")).length).toBeGreaterThan(0);
    expect(screen.getAllByText("Biryani").length).toBeGreaterThan(0);
  });

  it("deletes a conversation with confirmation", async () => {
    const user = userEvent.setup();
    chatApiMocks.listConversations.mockResolvedValue([
      { conversation_id: "conv-1", title: "Paneer options", last_message_preview: "Try..." },
    ]);
    chatApiMocks.deleteConversation.mockResolvedValue({ success: true, conversation_id: "conv-1" });

    renderChat();
    await screen.findAllByText("Paneer options");

    await user.click(screen.getAllByRole("button", { name: /delete paneer options/i })[0]);
    await user.click(screen.getAllByRole("button", { name: /confirm delete paneer options/i })[0]);

    await waitFor(() => {
      expect(chatApiMocks.deleteConversation).toHaveBeenCalledWith("test-session-token", "conv-1");
    });
  });

  it("handles 401 by clearing session and redirecting to login", async () => {
    const user = userEvent.setup();
    chatApiMocks.sendChatMessage.mockRejectedValue(new ApiError(401, "unauthorized", "Invalid or expired session"));

    renderChat();

    await user.type(screen.getByLabelText(/message genie/i), "Hello");
    await user.click(screen.getByRole("button", { name: /send message/i }));

    await screen.findByText("LOGIN_PAGE");
    expect(useAuthStore.getState().session).toBeNull();
  });

  it("shows error and retry for backend unavailable", async () => {
    const user = userEvent.setup();
    chatApiMocks.sendChatMessage.mockRejectedValue(new ApiError(500, "http_error", "Internal server error"));

    renderChat();

    await user.type(screen.getByLabelText(/message genie/i), "Hello");
    await user.click(screen.getByRole("button", { name: /send message/i }));

    await screen.findByText("Internal server error");
    expect(screen.getByRole("button", { name: /retry/i })).toBeInTheDocument();
    expect(useAuthStore.getState().session?.token).toBe("test-session-token");
  });

  it("creates a new chat (resets active conversation)", async () => {
    const user = userEvent.setup();
    chatApiMocks.listConversations.mockResolvedValue([
      { conversation_id: "conv-1", title: "Old chat", last_message_preview: "Hi" },
    ]);
    chatApiMocks.getConversation.mockResolvedValue({
      conversation: { conversation_id: "conv-1", title: "Old chat" },
      messages: [{ role: "user", content: "Hi", created_at: "2026-01-01T00:00:00Z" }],
    });
    chatApiMocks.sendChatMessage.mockResolvedValue({
      conversation_id: "conv-2",
      response: "Fresh start",
      status: "ok",
    });

    renderChat();
    const oldChatButtons = await screen.findAllByRole("button", { name: "Old chat" });
    await user.click(oldChatButtons[0]);
    expect((await screen.findAllByText("Hi")).length).toBeGreaterThan(0);

    await user.click(screen.getAllByRole("button", { name: /new chat/i })[0]);
    await user.type(screen.getByLabelText(/message genie/i), "Start over");
    await user.click(screen.getByRole("button", { name: /send message/i }));

    await screen.findByText("Fresh start");
    expect(chatApiMocks.sendChatMessage).toHaveBeenLastCalledWith(
      "test-session-token",
      { message: "Start over", conversation_id: null },
    );
  });

  it("renders structured blocks from chat response (real backend contract shape)", async () => {
    const user = userEvent.setup();
    chatApiMocks.sendChatMessage.mockResolvedValue({
      conversation_id: "conv-1",
      response: "Here are some options.",
      status: "ok",
      structured_blocks: [
        {
          type: "restaurants",
          restaurants: [
            { id: "r1", name: "Spice Garden", cuisine: "Indian", city: "Bengaluru", rating: 4.4, priceBand: 2, isOpen: true },
          ],
        },
      ],
    });

    renderChat();
    await user.type(screen.getByLabelText(/message genie/i), "Find restaurants");
    await user.click(screen.getByRole("button", { name: /send message/i }));

    await screen.findByText("Here are some options.");
    expect((await screen.findAllByText("Spice Garden")).length).toBeGreaterThan(0);
  });

  it("restores structured blocks when reopening a conversation from history", async () => {
    const user = userEvent.setup();
    chatApiMocks.listConversations.mockResolvedValue([
      { conversation_id: "conv-1", title: "Restaurant search", last_message_preview: "Here are some options" },
    ]);
    chatApiMocks.getConversation.mockResolvedValue({
      conversation: { conversation_id: "conv-1", title: "Restaurant search" },
      messages: [
        { role: "user", content: "Find restaurants", created_at: "2026-01-01T00:00:00Z" },
        {
          role: "assistant",
          content: "Here are some options.",
          created_at: "2026-01-01T00:00:01Z",
          structured_blocks: [
            { type: "menu", restaurantName: "Spice Garden", dishes: [{ id: "d1", name: "Paneer Tikka", vegType: "VEG", price: 260, allergensDeclared: false, allergens: [] }] },
          ],
        },
      ],
    });

    renderChat();
    const convButtons = await screen.findAllByRole("button", { name: "Restaurant search" });
    await user.click(convButtons[0]);

    await screen.findByText("Here are some options.");
    expect((await screen.findAllByText("Paneer Tikka")).length).toBeGreaterThan(0);
    expect(screen.getByText(/not declared/i)).toBeInTheDocument();
  });

  it("renders checkout preview block as preview-only (no place-order action)", async () => {
    const user = userEvent.setup();
    chatApiMocks.sendChatMessage.mockResolvedValue({
      conversation_id: "conv-1",
      response: "Here is your checkout preview.",
      status: "ok",
      structured_blocks: [
        {
          type: "checkout_preview",
          preview: {
            cartId: "c1",
            addressId: "a1",
            address: { id: "a1", label: "HOME", line1: "12 MG Road", city: "Bengaluru", isDefault: true },
            restaurantGroups: [{ restaurantId: "r1", restaurantName: "Spice Garden", items: [{ dishId: "d1", dishName: "Paneer Tikka", quantity: 1, lineTotal: 260 }] }],
            itemTotal: 260,
            deliveryFee: 30,
            taxes: 20,
            grandTotal: 310,
            currency: "INR",
            confirmationRequired: true,
            confirmationId: "conf-1",
          },
        },
      ],
    });

    renderChat();
    await user.type(screen.getByLabelText(/message genie/i), "Checkout");
    await user.click(screen.getByRole("button", { name: /send message/i }));

    await screen.findByText("Here is your checkout preview.");
    expect(screen.getAllByText(/Checkout preview/i).length).toBeGreaterThan(0);
    expect(screen.getByText(/Preview only/i)).toBeInTheDocument();
    expect(screen.getByText(/Delivery address/i)).toBeInTheDocument();
    expect(screen.getAllByText(/12 MG Road/i).length).toBeGreaterThan(0);
    expect(screen.queryByRole("button", { name: /place order/i })).not.toBeInTheDocument();
  });

  it("renders addresses structured block and composes chat instruction from action", async () => {
    const user = userEvent.setup();
    chatApiMocks.sendChatMessage.mockResolvedValue({
      conversation_id: "conv-1",
      response: "Here are your saved addresses.",
      status: "ok",
      structured_blocks: [
        { type: "addresses", addresses: [{ id: "addr-1", label: "HOME", line1: "12 MG Road", city: "Bengaluru", isDefault: true }] },
      ],
    });

    renderChat();
    await user.type(screen.getByLabelText(/message genie/i), "Show my addresses");
    await user.click(screen.getByRole("button", { name: /send message/i }));

    await screen.findByText("Here are your saved addresses.");
    expect((await screen.findAllByText("HOME")).length).toBeGreaterThan(0);
    expect(screen.getByText(/Default/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /delete/i }));
    expect(screen.getByRole("dialog", { name: /delete address/i })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /send to genie/i })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /continue in chat/i }));
    expect(screen.getByLabelText(/message genie/i)).toHaveValue("Please delete address addr-1.");
  });

  it("submits structured interaction_response with same conversation id", async () => {
    const user = userEvent.setup();
    chatApiMocks.sendChatMessage
      .mockResolvedValueOnce({
        conversation_id: "conv-1",
        response: "Which city?",
        status: "ok",
        structured_blocks: [],
        interaction: { interaction_id: "int-1", kind: "single_select", prompt: "Choose a city", options: [{ id: "c1", label: "Bengaluru", value: "Bengaluru" }] },
      })
      .mockResolvedValueOnce({ conversation_id: "conv-1", response: "Great choice.", status: "ok", structured_blocks: [] });

    renderChat();
    await user.type(screen.getByLabelText(/message genie/i), "Find food");
    await user.click(screen.getByRole("button", { name: /send message/i }));
    await screen.findByText("Which city?");
    await user.click(screen.getByRole("button", { name: "Bengaluru" }));

    expect(chatApiMocks.sendChatMessage).toHaveBeenLastCalledWith(
      "test-session-token",
      { message: "Bengaluru", conversation_id: "conv-1", interaction_response: { interaction_id: "int-1", selected_option_id: "c1" } },
    );
  });

  it("prevents duplicate interaction submission and handles backend rejection", async () => {
    const user = userEvent.setup();
    chatApiMocks.sendChatMessage
      .mockResolvedValueOnce({
        conversation_id: "conv-1",
        response: "Confirm?",
        status: "ok",
        structured_blocks: [],
        interaction: { interaction_id: "int-2", kind: "confirmation", prompt: "Confirm?", options: [{ id: "yes", label: "Yes" }, { id: "no", label: "No" }] },
      })
      .mockRejectedValueOnce(new ApiError(409, "conflict", "Interaction expired"));

    renderChat();
    await user.type(screen.getByLabelText(/message genie/i), "Place order");
    await user.click(screen.getByRole("button", { name: /send message/i }));
    expect((await screen.findAllByText("Confirm?")).length).toBeGreaterThan(0);
    const yes = screen.getByRole("button", { name: /yes, confirm/i });
    await user.click(yes);
    await screen.findByText("Interaction expired");
    // only the initial message + the one interaction submit were attempted
    expect(chatApiMocks.sendChatMessage).toHaveBeenCalledTimes(2);
  });

  it("keeps evaluator and customer session types separate (evaluator token used as-is)", async () => {
    const user = userEvent.setup();
    useAuthStore.setState({
      session: { token: "eval-session-token", user: null, sessionType: "evaluation", expiresIn: 1800 },
      hasHydrated: true,
    });
    chatApiMocks.sendChatMessage.mockResolvedValue({
      conversation_id: "conv-e1",
      response: "Evaluator response",
      status: "ok",
    });

    renderChat();
    await user.type(screen.getByLabelText(/message genie/i), "Test");
    await user.click(screen.getByRole("button", { name: /send message/i }));

    await screen.findByText("Evaluator response");
    expect(chatApiMocks.sendChatMessage).toHaveBeenCalledWith(
      "eval-session-token",
      { message: "Test", conversation_id: null },
    );
    expect(useAuthStore.getState().session?.sessionType).toBe("evaluation");
  });
});
