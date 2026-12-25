import { apiClient } from "@/lib/apiClient";
import type {
  ProductReview,
  ProductReviewAiSummary,
  ProductReviewsSummary,
  ReviewEligibilityResponse,
  SizeTwinResponse,
  SubmitReviewPayload,
} from "./types";

export function fetchSizeTwin(
  slug: string,
  heightCm: number,
  weightKg: number,
): Promise<SizeTwinResponse> {
  return apiClient.get<SizeTwinResponse>(
    `/api/v1/products/${encodeURIComponent(slug)}/size-twin?heightCm=${heightCm}&weightKg=${weightKg}`,
    { skipAuth: true },
  );
}

export function getProductReviews(slug: string): Promise<ProductReviewsSummary> {
  return apiClient.get<ProductReviewsSummary>(
    `/api/v1/products/${encodeURIComponent(slug)}/reviews`,
    { skipAuth: true },
  );
}

export function fetchProductReviewSummary(
  slug: string,
): Promise<ProductReviewAiSummary> {
  return apiClient.get<ProductReviewAiSummary>(
    `/api/v1/products/${encodeURIComponent(slug)}/reviews/summary`,
    { skipAuth: true },
  );
}

export function getReviewEligibility(slug: string): Promise<ReviewEligibilityResponse> {
  return apiClient.get<ReviewEligibilityResponse>(
    `/api/v1/products/${encodeURIComponent(slug)}/reviews/eligibility`,
  );
}

export function submitReview(
  slug: string,
  payload: SubmitReviewPayload,
): Promise<ProductReview> {
  return apiClient.post<ProductReview>(
    `/api/v1/products/${encodeURIComponent(slug)}/reviews`,
    payload,
  );
}
