import { useQuery } from "@tanstack/react-query";
import { fetchLoyaltyOverview, fetchLoyaltyTiers } from "./loyaltyApi";

export const LOYALTY_QUERY_KEYS = {
  overview: ["loyalty", "me"] as const,
  tiers: ["loyalty", "tiers"] as const,
};

export function useLoyaltyOverviewQuery(enabled = true) {
  return useQuery({
    queryKey: LOYALTY_QUERY_KEYS.overview,
    queryFn: fetchLoyaltyOverview,
    enabled,
    staleTime: 30_000,
  });
}

export function useLoyaltyTiersQuery() {
  return useQuery({
    queryKey: LOYALTY_QUERY_KEYS.tiers,
    queryFn: fetchLoyaltyTiers,
    staleTime: 300_000,
  });
}
