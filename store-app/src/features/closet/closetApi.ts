import { apiClient } from "@/lib/apiClient";
import type {
  ClosetItem,
  ClosetOverview,
  ClosetWearSource,
  ClosetWearStat,
  CreateCalendarEntryRequest,
  CreateCalendarEntryResponse,
  CreateClosetItemRequest,
  OutfitCalendarEntry,
  ToggleCalendarWornResponse,
} from "./types";

export function fetchClosetOverview(): Promise<ClosetOverview> {
  return apiClient.get<ClosetOverview>("/api/v1/closet");
}

export function addClosetItem(body: CreateClosetItemRequest): Promise<ClosetItem> {
  return apiClient.post<ClosetItem>("/api/v1/closet", body);
}

export function deleteClosetItem(id: number): Promise<void> {
  return apiClient.delete<void>(`/api/v1/closet/${id}`);
}

export function fetchWearStats(): Promise<ClosetWearStat[]> {
  return apiClient.get<ClosetWearStat[]>("/api/v1/closet/wear-stats");
}

export function recordClosetWear(
  itemSource: ClosetWearSource,
  itemRefId: number,
): Promise<ClosetWearStat> {
  return apiClient.post<ClosetWearStat>("/api/v1/closet/wear", {
    itemSource,
    itemRefId,
  });
}

export function fetchClosetCalendar(
  from: string,
  to: string,
): Promise<OutfitCalendarEntry[]> {
  return apiClient.get<OutfitCalendarEntry[]>(
    `/api/v1/closet/calendar?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`,
  );
}

export function createCalendarEntry(
  payload: CreateCalendarEntryRequest,
): Promise<CreateCalendarEntryResponse> {
  return apiClient.post<CreateCalendarEntryResponse>("/api/v1/closet/calendar", payload);
}

export function toggleCalendarWorn(
  id: number,
  worn: boolean,
): Promise<ToggleCalendarWornResponse> {
  return apiClient.patch<ToggleCalendarWornResponse>(
    `/api/v1/closet/calendar/${id}/worn`,
    { worn },
  );
}

export function deleteCalendarEntry(id: number): Promise<void> {
  return apiClient.delete<void>(`/api/v1/closet/calendar/${id}`);
}
