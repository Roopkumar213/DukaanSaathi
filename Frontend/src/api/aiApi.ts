import { apiClient } from './client';

export interface ParsedItem {
  name: string;
  quantity: number | null;
  unit: string;
  estimatedPrice: number | null;
}

export interface NaturalSaleParseResponse {
  customerName: string | null;
  items: ParsedItem[];
  totalAmount: number | null;
  amountPaid: number | null;
  amountCredit: number | null;
  paymentMode: string | null;
  confidenceScore: number | null;
  rawText: string;
}

export interface ConversationTurn {
  id: string;
  day: string;
  time: number;
  question: string;
  answer: string;
  voice: boolean;
}

export interface AiQueryResponse {
  turn?: ConversationTurn;
  queryType: string;
  reply: string;
  data: any;
  actionLabel?: string;
  actionPage?: string;
}

export const aiApi = {
  history: async (date?: string, before?: string) => {
    const res = await apiClient.get<{turns: ConversationTurn[]; next: string | null}>(
      '/ai/history', { params: { date: date || undefined, before } }
    );
    return res.data;
  },
  parseSale: async (text: string): Promise<NaturalSaleParseResponse> => {
    const res = await apiClient.post<NaturalSaleParseResponse>('/ai/parse-sale', { text });
    return res.data;
  },
  query: async (question: string, language?: string): Promise<AiQueryResponse> => {
    const res = await apiClient.post<AiQueryResponse>('/ai/query', { question, language });
    return res.data;
  },
  ask: async (prompt: string): Promise<{ reply: string }> => {
    const res = await apiClient.post<{ reply: string }>('/ai/ask', { prompt });
    return res.data;
  },
};
