import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { deleteConversation, getConversation, listConversations } from "@/lib/api/chat";
import type { ConversationDetail, ConversationSummary } from "@/lib/types/chat";

export const chatKeys = {
  all: ["chat"] as const,
  conversations: (token: string | null) => ["chat", "conversations", token] as const,
  conversation: (token: string | null, id: string | null) => ["chat", "conversation", token, id] as const,
};

export function useConversationsQuery(token: string | null) {
  return useQuery<ConversationSummary[]>({
    queryKey: chatKeys.conversations(token),
    queryFn: ({ signal }) => listConversations(token as string, signal),
    enabled: Boolean(token),
  });
}

export function useConversationQuery(token: string | null, conversationId: string | null) {
  return useQuery<ConversationDetail>({
    queryKey: chatKeys.conversation(token, conversationId),
    queryFn: ({ signal }) => getConversation(token as string, conversationId as string, signal),
    enabled: Boolean(token && conversationId),
  });
}

export function useDeleteConversationMutation(token: string | null) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (conversationId: string) => deleteConversation(token as string, conversationId),
    onSuccess: async (_data, conversationId) => {
      await queryClient.invalidateQueries({ queryKey: chatKeys.conversations(token) });
      queryClient.removeQueries({ queryKey: chatKeys.conversation(token, conversationId) });
    },
  });
}
