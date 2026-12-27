import { apiRequest } from "@/lib/api/client";
import type { ChatRequest, ChatResponse, ConversationDetail, ConversationSummary } from "@/lib/types/chat";

export function sendChatMessage(
  token: string,
  payload: ChatRequest,
  signal?: AbortSignal,
): Promise<ChatResponse> {
  return apiRequest<ChatResponse>("/api/v1/chat", {
    method: "POST",
    token,
    body: {
      message: payload.message,
      conversation_id: payload.conversation_id ?? null,
      ...(payload.interaction_response ? { interaction_response: payload.interaction_response } : {}),
    },
    signal,
  });
}

export function listConversations(token: string, signal?: AbortSignal): Promise<ConversationSummary[]> {
  return apiRequest<ConversationSummary[]>("/api/v1/conversations", {
    method: "GET",
    token,
    signal,
  });
}

export function getConversation(
  token: string,
  conversationId: string,
  signal?: AbortSignal,
): Promise<ConversationDetail> {
  return apiRequest<ConversationDetail>(`/api/v1/conversations/${encodeURIComponent(conversationId)}`, {
    method: "GET",
    token,
    signal,
  });
}

export function deleteConversation(
  token: string,
  conversationId: string,
): Promise<{ success: boolean; conversation_id: string }> {
  return apiRequest<{ success: boolean; conversation_id: string }>(
    `/api/v1/conversations/${encodeURIComponent(conversationId)}`,
    {
      method: "DELETE",
      token,
    },
  );
}
