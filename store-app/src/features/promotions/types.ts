export interface PromotionEvaluateItem {
  variantId: number;
  quantity: number;
}

export interface EvaluatePromotionsRequest {
  items: PromotionEvaluateItem[];
}

export interface AppliedBundle {
  code: string;
  name: string;
  discountAmount: number;
}

export interface GwpGift {
  ruleCode: string;
  ruleName: string;
  variantId: number;
  productName: string;
  quantity: number;
}

export interface UpcomingGwp {
  ruleName: string;
  minOrderAmount: number;
  remainingAmount: number;
}

export interface EvaluatePromotionsResponse {
  appliedBundles: AppliedBundle[];
  gwpGifts: GwpGift[];
  totalBundleDiscount: number;
  upcomingGwp: UpcomingGwp | null;
  warnings: string[];
}
