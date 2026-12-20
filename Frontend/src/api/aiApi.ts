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

export interface AiQueryResponse {
  queryType: string;
  reply: string;
  data: any;
  actionLabel?: string;
  actionPage?: string;
}

export const aiApi = {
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
