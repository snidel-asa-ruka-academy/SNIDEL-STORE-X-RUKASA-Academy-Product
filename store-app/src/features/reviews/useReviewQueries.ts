import { useQuery } from "@tanstack/react-query";
import { fetchSizeTwin } from "./reviewApi";

export const REVIEW_QUERY_KEYS = {
  sizeTwin: (slug: string, heightCm: number, weightKg: number) =>
    ["reviews", slug, "size-twin", heightCm, weightKg] as const,
};

export function useSizeTwinQuery(
  slug: string,
  heightCm: number,
  weightKg: number,
  enabled: boolean,
) {
  return useQuery({
    queryKey: REVIEW_QUERY_KEYS.sizeTwin(slug, heightCm, weightKg),
    queryFn: () => fetchSizeTwin(slug, heightCm, weightKg),
    enabled: Boolean(slug) && enabled,
    staleTime: 60_000,
  });
}
