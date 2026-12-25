import { apiClient } from "@/lib/apiClient";
import type { CreateLookbookRequest, LookbookResponse } from "./types";

const DEFAULT_SHARE_BASE_URL = "https://snidel-store-web.vercel.app";

export function fetchMyLookbooks(): Promise<LookbookResponse[]> {
  return apiClient.get<LookbookResponse[]>("/api/v1/lookbooks/me");
}

export function createLookbook(body: CreateLookbookRequest): Promise<LookbookResponse> {
  return apiClient.post<LookbookResponse>("/api/v1/lookbooks", body);
}

export function deleteLookbook(id: number): Promise<void> {
  return apiClient.delete<void>(`/api/v1/lookbooks/${id}`);
}

export function fetchSharedLookbook(shareSlug: string): Promise<LookbookResponse> {
  return apiClient.get<LookbookResponse>(
    `/api/v1/lookbooks/${encodeURIComponent(shareSlug)}`,
    { skipAuth: true },
  );
}

export function buildLookbookShareUrl(shareSlug: string): string {
  const baseUrl = (
    process.env.EXPO_PUBLIC_LANDING_URL ?? DEFAULT_SHARE_BASE_URL
  ).replace(/\/+$/, "");
  return `${baseUrl}/my-select/${encodeURIComponent(shareSlug)}`;
}
