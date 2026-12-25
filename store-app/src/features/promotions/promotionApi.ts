import { apiClient } from "@/lib/apiClient";
import type { EvaluatePromotionsResponse, PromotionEvaluateItem } from "./types";

export function evaluatePromotions(
  items: PromotionEvaluateItem[],
): Promise<EvaluatePromotionsResponse> {
  return apiClient.post<EvaluatePromotionsResponse>(
    "/api/v1/promotions/evaluate",
    { items },
    { skipAuth: true },
  );
}
