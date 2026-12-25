import { apiClient } from "@/lib/apiClient";
import { evaluatePromotions } from "./promotionApi";
import {
  buildPromotionItemsKey,
  PROMOTION_QUERY_KEYS,
} from "./usePromotionQueries";
import type { EvaluatePromotionsResponse } from "./types";

jest.mock("@/lib/apiClient", () => ({
  apiClient: {
    get: jest.fn(),
    post: jest.fn(),
  },
}));

const mockPost = apiClient.post as jest.Mock;

const response: EvaluatePromotionsResponse = {
  appliedBundles: [
    { code: "BUNDLE10", name: "Ưu đãi combo 10%", discountAmount: 300000 },
  ],
  gwpGifts: [
    {
      ruleCode: "GWP_TOTE",
      ruleName: "Túi tote giới hạn",
      variantId: 901,
      productName: "Limited Canvas Tote",
      quantity: 1,
    },
  ],
  totalBundleDiscount: 300000,
  upcomingGwp: null,
  warnings: [],
};

describe("promotionApi", () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  it("posts cart items to evaluate promotions with skipAuth", async () => {
    const items = [
      { variantId: 201, quantity: 1 },
      { variantId: 202, quantity: 2 },
    ];
    mockPost.mockResolvedValue(response);

    await expect(evaluatePromotions(items)).resolves.toEqual(response);
    expect(mockPost).toHaveBeenCalledTimes(1);
    expect(mockPost).toHaveBeenCalledWith(
      "/api/v1/promotions/evaluate",
      { items },
      { skipAuth: true },
    );
  });

  it("propagates errors from the api client", async () => {
    const error = { status: 400, code: "VALIDATION_ERROR", title: "Bad request" };
    mockPost.mockRejectedValueOnce(error);

    await expect(evaluatePromotions([{ variantId: 201, quantity: 1 }])).rejects.toBe(error);
  });

  it("normalizes item order into a stable query key", () => {
    const a = buildPromotionItemsKey([
      { variantId: 202, quantity: 2 },
      { variantId: 201, quantity: 1 },
    ]);
    const b = buildPromotionItemsKey([
      { variantId: 201, quantity: 1 },
      { variantId: 202, quantity: 2 },
    ]);

    expect(a).toBe(b);
    expect(a).toBe("201:1,202:2");
    expect(PROMOTION_QUERY_KEYS.evaluate(a)).toEqual([
      "promotions",
      "evaluate",
      "201:1,202:2",
    ]);
  });
});
