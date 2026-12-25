import { apiClient } from "@/lib/apiClient";
import { fetchLoyaltyOverview, fetchLoyaltyTiers } from "./loyaltyApi";
import { LOYALTY_QUERY_KEYS } from "./useLoyaltyQueries";
import type { LoyaltyOverview, LoyaltyTier } from "./types";

jest.mock("@/lib/apiClient", () => ({
  apiClient: {
    get: jest.fn(),
    post: jest.fn(),
  },
}));

const mockGet = apiClient.get as jest.Mock;

const overview: LoyaltyOverview = {
  tier: "GOLD",
  tierDisplayName: "Gold",
  lifetimeSpend: 12000000,
  pointsBalance: 1200,
  storeCreditBalance: 50000,
  pointsMultiplier: 1.5,
  earlyAccessHours: 1,
  freeShipping: false,
  nextTier: "MUSE_VIP",
  nextTierDisplayName: "Muse VIP",
  amountToNextTier: 13000000,
  pointsPerRedeemUnit: 100,
  redeemUnitValueVnd: 50000,
  updatedAt: "2026-12-25T00:00:00Z",
};

const tiers: LoyaltyTier[] = [
  {
    tierCode: "SILVER",
    displayName: "Silver",
    minLifetimeSpend: 0,
    pointsMultiplier: 1,
    earlyAccessHours: 0,
    freeShipping: false,
    displayOrder: 1,
  },
];

describe("loyaltyApi", () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  it("fetches the signed-in loyalty overview with auth", async () => {
    mockGet.mockResolvedValue(overview);

    await expect(fetchLoyaltyOverview()).resolves.toEqual(overview);
    expect(mockGet).toHaveBeenCalledTimes(1);
    expect(mockGet).toHaveBeenCalledWith("/api/v1/loyalty/me");
  });

  it("fetches public loyalty tiers with skipAuth", async () => {
    mockGet.mockResolvedValue(tiers);

    await expect(fetchLoyaltyTiers()).resolves.toEqual(tiers);
    expect(mockGet).toHaveBeenCalledTimes(1);
    expect(mockGet).toHaveBeenCalledWith("/api/v1/loyalty/tiers", { skipAuth: true });
  });

  it("propagates errors from the api client", async () => {
    const error = { status: 401, code: "UNAUTHORIZED", title: "Unauthorized" };
    mockGet.mockRejectedValueOnce(error);
    mockGet.mockRejectedValueOnce(error);

    await expect(fetchLoyaltyOverview()).rejects.toBe(error);
    await expect(fetchLoyaltyTiers()).rejects.toBe(error);
  });

  it("builds the loyalty query keys", () => {
    expect(LOYALTY_QUERY_KEYS.overview).toEqual(["loyalty", "me"]);
    expect(LOYALTY_QUERY_KEYS.tiers).toEqual(["loyalty", "tiers"]);
  });
});
