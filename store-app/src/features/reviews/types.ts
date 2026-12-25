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
