import { apiClient } from "@/lib/apiClient";
import type { ProductSummary } from "@/types/api";

export type VibeSearchMode = "AI_VIBE" | "KEYWORD_FALLBACK";

export interface VibeSearchItem {
  product: ProductSummary;
  matchScore: number;
  matchReason: string;
  vibeTags: string[];
}

export interface VibeSearchResponse {
  query: string;
  mode: VibeSearchMode;
  summary: string;
  items: VibeSearchItem[];
}

export function buildVibeSearchQueryString(q: string, limit = 6): string {
  const params = new URLSearchParams();
  params.set("q", q.trim());
  params.set("limit", String(limit));
  return `?${params.toString()}`;
}

/** Semantic vibe/context search; backend falls back to keyword scoring when AI is unavailable. */
export function searchByVibe(q: string, limit = 6): Promise<VibeSearchResponse> {
  return apiClient.get<VibeSearchResponse>(
    `/api/v1/products/vibe-search${buildVibeSearchQueryString(q, limit)}`,
    { skipAuth: true },
  );
}
