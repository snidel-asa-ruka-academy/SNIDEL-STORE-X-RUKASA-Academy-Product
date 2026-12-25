import { useQuery } from "@tanstack/react-query";
import { apiClient } from "@/lib/apiClient";

export interface DemandSignals {
  productSlug: string;
  waitingRestockCount: number;
  wishlistCount: number;
}

export const DEMAND_QUERY_KEYS = {
  demandSignals: (slug: string) => ["catalog", "demand-signals", slug] as const,
};

/** Public demand counters (restock waiters + wishlist saves) for the PDP pill. */
export function fetchDemandSignals(slug: string): Promise<DemandSignals> {
  return apiClient.get<DemandSignals>(
    `/api/v1/products/${encodeURIComponent(slug)}/demand-signals`,
    { skipAuth: true },
  );
}

export function useDemandSignalsQuery(slug: string | undefined) {
  return useQuery({
    queryKey: DEMAND_QUERY_KEYS.demandSignals(slug ?? ""),
    queryFn: () => fetchDemandSignals(slug ?? ""),
    enabled: Boolean(slug),
    staleTime: 60_000,
    retry: false,
  });
}
