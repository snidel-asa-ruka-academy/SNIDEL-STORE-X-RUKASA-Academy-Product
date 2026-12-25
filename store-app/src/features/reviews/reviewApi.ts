import { apiClient } from "@/lib/apiClient";
import type { SizeTwinResponse } from "./types";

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
