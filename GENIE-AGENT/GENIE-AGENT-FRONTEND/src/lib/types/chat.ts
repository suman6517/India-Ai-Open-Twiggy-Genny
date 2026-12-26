export type ChatRequest = {
  message: string;
  conversation_id?: string | null;
};

export type ChatResponse = {
  conversation_id: string;
  response: string;
  status: string;
  structured_blocks?: unknown[];
};

export type ConversationSummary = {
  conversation_id: string;
  title?: string | null;
  status?: string;
  created_at?: string;
  updated_at?: string;
  last_message_preview?: string | null;
};

export type ConversationMessage = {
  role: "user" | "assistant" | "system" | string;
  content: string;
  created_at?: string;
  structured_blocks?: unknown[] | null;
};

export type ConversationDetail = {
  conversation_id?: string | null;
  conversation?: ConversationSummary | null;
  messages: ConversationMessage[];
};
