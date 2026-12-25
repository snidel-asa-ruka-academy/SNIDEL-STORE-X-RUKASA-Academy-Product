import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  fetchProductReviewSummary,
  fetchSizeTwin,
  getProductReviews,
  getReviewEligibility,
  submitReview,
} from "./reviewApi";
import type { SubmitReviewPayload } from "./types";

export const REVIEW_QUERY_KEYS = {
  all: (slug: string) => ["reviews", slug] as const,
  product: (slug: string) => ["reviews", slug, "product"] as const,
  aiSummary: (slug: string) => ["reviews", slug, "ai-summary"] as const,
  eligibility: (slug: string) => ["reviews", slug, "eligibility"] as const,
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

export function useProductReviewsQuery(slug: string) {
  return useQuery({
    queryKey: REVIEW_QUERY_KEYS.product(slug),
    queryFn: () => getProductReviews(slug),
    enabled: Boolean(slug),
    staleTime: 60_000,
  });
}

export function useProductReviewSummaryQuery(slug: string) {
  return useQuery({
    queryKey: REVIEW_QUERY_KEYS.aiSummary(slug),
    queryFn: () => fetchProductReviewSummary(slug),
    enabled: Boolean(slug),
    staleTime: 300_000,
  });
}

export function useReviewEligibilityQuery(slug: string, enabled: boolean) {
  return useQuery({
    queryKey: REVIEW_QUERY_KEYS.eligibility(slug),
    queryFn: () => getReviewEligibility(slug),
    enabled: Boolean(slug) && enabled,
    staleTime: 30_000,
  });
}

export function useSubmitReviewMutation(slug: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SubmitReviewPayload) => submitReview(slug, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: REVIEW_QUERY_KEYS.product(slug) });
      void queryClient.invalidateQueries({ queryKey: REVIEW_QUERY_KEYS.eligibility(slug) });
      void queryClient.invalidateQueries({
        queryKey: ["reviews", slug, "size-twin"],
      });
    },
  });
}
