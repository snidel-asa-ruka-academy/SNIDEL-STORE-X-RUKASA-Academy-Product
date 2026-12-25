import { apiClient } from "@/lib/apiClient";
import {
  fetchProductReviewSummary,
  getProductReviews,
  getReviewEligibility,
  submitReview,
} from "./reviewApi";
import { REVIEW_QUERY_KEYS } from "./useReviewQueries";

jest.mock("@/lib/apiClient", () => ({
  apiClient: {
    get: jest.fn(),
    post: jest.fn(),
  },
}));

const mockGet = apiClient.get as jest.Mock;
const mockPost = apiClient.post as jest.Mock;

describe("reviewApi", () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  it("encodes the slug and fetches product reviews with skipAuth", async () => {
    const slug = "vay/den & trang";
    const summary = {
      averageRating: 4.5,
      totalCount: 2,
      ratingCounts: { "1": 0, "2": 0, "3": 0, "4": 1, "5": 1 },
      fitCounts: { RUNS_SMALL: 0, TRUE_TO_SIZE: 2, RUNS_LARGE: 0 },
      reviews: [],
    };
    mockGet.mockResolvedValue(summary);

    await expect(getProductReviews(slug)).resolves.toEqual(summary);
    expect(mockGet).toHaveBeenCalledTimes(1);
    expect(mockGet).toHaveBeenCalledWith(
      `/api/v1/products/${encodeURIComponent(slug)}/reviews`,
      { skipAuth: true },
    );
  });

  it("fetches the AI review summary with skipAuth", async () => {
    const slug = "vay/den & trang";
    const summary = {
      available: true as const,
      reviewCount: 5,
      prosSummary: "Chất liệu đẹp, tôn dáng.",
      cautionSummary: "Hơi ôm phần eo.",
      fitVerdict: "Nên chọn lớn hơn 1 size.",
      modelName: "gemini-2.5-flash",
      generatedAt: "2026-12-25T03:30:00Z",
    };
    mockGet.mockResolvedValue(summary);

    await expect(fetchProductReviewSummary(slug)).resolves.toEqual(summary);
    expect(mockGet).toHaveBeenCalledTimes(1);
    expect(mockGet).toHaveBeenCalledWith(
      `/api/v1/products/${encodeURIComponent(slug)}/reviews/summary`,
      { skipAuth: true },
    );
  });

  it("fetches review eligibility without skipAuth", async () => {
    const eligibility = {
      eligible: true,
      alreadyReviewed: false,
      purchasedSize: "M",
      reason: null,
    };
    mockGet.mockResolvedValue(eligibility);

    await expect(getReviewEligibility("ribbon-tweed-mini-dress")).resolves.toEqual(
      eligibility,
    );
    expect(mockGet).toHaveBeenCalledWith(
      "/api/v1/products/ribbon-tweed-mini-dress/reviews/eligibility",
    );
  });

  it("submits a review as a POST with the exact payload", async () => {
    const payload = {
      rating: 5,
      fitFeedback: "TRUE_TO_SIZE" as const,
      heightCm: 160,
      weightKg: 50,
      comment: "Chất liệu đẹp, form chuẩn.",
    };
    const created = {
      id: 12,
      reviewerName: "Khách hàng",
      rating: 5,
      fitFeedback: "TRUE_TO_SIZE" as const,
      purchasedSize: "M",
      heightCm: 160,
      weightKg: 50,
      comment: "Chất liệu đẹp, form chuẩn.",
      verifiedPurchase: true,
      createdAt: "2026-12-25T08:00:00Z",
    };
    mockPost.mockResolvedValue(created);

    await expect(submitReview("vay/den & trang", payload)).resolves.toEqual(created);
    expect(mockPost).toHaveBeenCalledTimes(1);
    expect(mockPost).toHaveBeenCalledWith(
      `/api/v1/products/${encodeURIComponent("vay/den & trang")}/reviews`,
      payload,
    );
  });

  it("propagates errors from the api client", async () => {
    const error = { status: 403, code: "REVIEW_NOT_PURCHASED", title: "Forbidden" };
    mockGet.mockRejectedValueOnce(error);
    mockPost.mockRejectedValueOnce(error);

    await expect(getProductReviews("ribbon-tweed-mini-dress")).rejects.toBe(error);
    await expect(
      submitReview("ribbon-tweed-mini-dress", {
        rating: 4,
        fitFeedback: "RUNS_LARGE",
        comment: "Hơi rộng.",
      }),
    ).rejects.toBe(error);
  });

  it("builds the reviews query keys", () => {
    expect(REVIEW_QUERY_KEYS.product("ribbon-tweed-mini-dress")).toEqual([
      "reviews",
      "ribbon-tweed-mini-dress",
      "product",
    ]);
    expect(REVIEW_QUERY_KEYS.aiSummary("ribbon-tweed-mini-dress")).toEqual([
      "reviews",
      "ribbon-tweed-mini-dress",
      "ai-summary",
    ]);
    expect(REVIEW_QUERY_KEYS.eligibility("ribbon-tweed-mini-dress")).toEqual([
      "reviews",
      "ribbon-tweed-mini-dress",
      "eligibility",
    ]);
    expect(REVIEW_QUERY_KEYS.sizeTwin("ribbon-tweed-mini-dress", 160, 50)).toEqual([
      "reviews",
      "ribbon-tweed-mini-dress",
      "size-twin",
      160,
      50,
    ]);
  });
});
