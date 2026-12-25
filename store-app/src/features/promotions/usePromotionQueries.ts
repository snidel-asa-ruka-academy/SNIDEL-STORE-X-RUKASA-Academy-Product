import { useQuery } from "@tanstack/react-query";
import { evaluatePromotions } from "./promotionApi";
import type { PromotionEvaluateItem } from "./types";

/** Stable signature for a cart's variant/quantity pairs, order-independent. */
export function buildPromotionItemsKey(items: PromotionEvaluateItem[]): string {
  return items
    .map((item) => `${item.variantId}:${item.quantity}`)
    .sort()
    .join(",");
}

export const PROMOTION_QUERY_KEYS = {
  evaluate: (itemsKey: string) => ["promotions", "evaluate", itemsKey] as const,
};

export function useEvaluatePromotionsQuery(
  items: PromotionEvaluateItem[],
  enabled = true,
) {
  const itemsKey = buildPromotionItemsKey(items);
  return useQuery({
    queryKey: PROMOTION_QUERY_KEYS.evaluate(itemsKey),
    queryFn: () => evaluatePromotions(items),
    enabled: enabled && items.length > 0,
    staleTime: 30_000,
    retry: false,
  });
}
