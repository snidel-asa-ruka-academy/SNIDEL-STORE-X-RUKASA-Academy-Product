import { apiClient } from "@/lib/apiClient";
import type { ClosetItem, ClosetOverview, CreateClosetItemRequest } from "./types";

export function fetchClosetOverview(): Promise<ClosetOverview> {
  return apiClient.get<ClosetOverview>("/api/v1/closet");
}

export function addClosetItem(body: CreateClosetItemRequest): Promise<ClosetItem> {
  return apiClient.post<ClosetItem>("/api/v1/closet", body);
}

export function deleteClosetItem(id: number): Promise<void> {
  return apiClient.delete<void>(`/api/v1/closet/${id}`);
}
