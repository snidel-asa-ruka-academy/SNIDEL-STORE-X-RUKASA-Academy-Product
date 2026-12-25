export type LoyaltyTierCode = "SILVER" | "GOLD" | "MUSE_VIP" | (string & {});

export interface LoyaltyOverview {
  tier: LoyaltyTierCode;
  tierDisplayName: string;
  lifetimeSpend: number;
  pointsBalance: number;
  storeCreditBalance: number;
  pointsMultiplier: number;
  earlyAccessHours: number;
  freeShipping: boolean;
  nextTier?: LoyaltyTierCode | null;
  nextTierDisplayName?: string | null;
  amountToNextTier: number;
  pointsPerRedeemUnit: number;
  redeemUnitValueVnd: number;
  updatedAt?: string | null;
}

export interface LoyaltyTier {
  tierCode: LoyaltyTierCode;
  displayName: string;
  minLifetimeSpend: number;
  pointsMultiplier: number;
  earlyAccessHours: number;
  freeShipping: boolean;
  displayOrder: number;
}
