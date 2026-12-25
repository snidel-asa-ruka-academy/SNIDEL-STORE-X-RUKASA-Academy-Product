export type FitFeedback = "RUNS_SMALL" | "TRUE_TO_SIZE" | "RUNS_LARGE";

export type ConfidenceSource = "REVIEWS" | "SIZE_CHART_FALLBACK";

export interface FitBreakdown {
  runsSmallCount: number;
  trueToSizeCount: number;
  runsLargeCount: number;
}

export interface SizeTwinReviewItem {
  reviewerName: string;
  heightCm: number | null;
  weightKg: number | null;
  purchasedSize: string | null;
  fitFeedback: FitFeedback;
  rating: number;
  comment: string;
}

export interface HemGuide {
  garmentType: string;
  label: string;
  relativePositionPct: number;
}

export interface ProductReview {
  id: number;
  reviewerName: string;
  rating: number;
  fitFeedback: FitFeedback;
  purchasedSize: string | null;
  heightCm: number | null;
  weightKg: number | null;
  comment: string;
  verifiedPurchase: boolean;
  createdAt: string;
}

export interface ProductReviewsSummary {
  averageRating: number;
  totalCount: number;
  ratingCounts: Record<string, number>;
  fitCounts: Record<FitFeedback, number>;
  reviews: ProductReview[];
}

export interface ProductReviewAiSummaryAvailable {
  available: true;
  reviewCount: number;
  prosSummary: string;
  cautionSummary: string;
  fitVerdict: string;
  modelName: string;
  generatedAt: string;
}

export interface ProductReviewAiSummaryUnavailable {
  available: false;
  publishedCount: number;
  minRequired: number;
}

export type ProductReviewAiSummary =
  | ProductReviewAiSummaryAvailable
  | ProductReviewAiSummaryUnavailable;

export interface ReviewEligibilityResponse {
  eligible: boolean;
  alreadyReviewed: boolean;
  purchasedSize: string | null;
  reason: string | null;
}

export interface SubmitReviewPayload {
  rating: number;
  fitFeedback: FitFeedback;
  heightCm?: number | null;
  weightKg?: number | null;
  comment: string;
}

export interface SizeTwinResponse {
  productSlug: string;
  heightCm: number;
  weightKg: number;
  toleranceHeightCm: number;
  toleranceWeightKg: number;
  matchedCount: number;
  totalReviewsWithBody: number;
  recommendedSize: string | null;
  recommendedSizeSharePct: number;
  confidenceSource: ConfidenceSource;
  fitBreakdown: FitBreakdown;
  sizeCounts: Record<string, number>;
  twins: SizeTwinReviewItem[];
  hemGuide: HemGuide;
}
