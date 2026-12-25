import { apiClient } from "@/lib/apiClient";
import type { LoyaltyOverview, LoyaltyTier } from "./types";

export function fetchLoyaltyOverview(): Promise<LoyaltyOverview> {
  return apiClient.get<LoyaltyOverview>("/api/v1/loyalty/me");
}

export function fetchLoyaltyTiers(): Promise<LoyaltyTier[]> {
  return apiClient.get<LoyaltyTier[]>("/api/v1/loyalty/tiers", { skipAuth: true });
}
