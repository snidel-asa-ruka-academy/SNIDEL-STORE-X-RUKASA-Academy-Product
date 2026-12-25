import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  addClosetItem,
  createCalendarEntry,
  deleteCalendarEntry,
  deleteClosetItem,
  fetchClosetCalendar,
  fetchClosetOverview,
  fetchWearStats,
  recordClosetWear,
  toggleCalendarWorn,
} from "./closetApi";
import type {
  ClosetWearSource,
  CreateCalendarEntryRequest,
  CreateClosetItemRequest,
} from "./types";

export const CLOSET_QUERY_KEYS = {
  overview: ["closet", "overview"] as const,
  wearStats: ["closet", "wear-stats"] as const,
  calendarRoot: ["closet", "calendar"] as const,
  calendar: (from: string, to: string) => ["closet", "calendar", from, to] as const,
};

export function useClosetOverviewQuery(enabled: boolean) {
  return useQuery({
    queryKey: CLOSET_QUERY_KEYS.overview,
    queryFn: fetchClosetOverview,
    enabled,
  });
}

export function useAddClosetItemMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: CreateClosetItemRequest) => addClosetItem(body),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: CLOSET_QUERY_KEYS.overview });
    },
  });
}

export function useDeleteClosetItemMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => deleteClosetItem(id),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: CLOSET_QUERY_KEYS.overview });
      void qc.invalidateQueries({ queryKey: CLOSET_QUERY_KEYS.wearStats });
    },
  });
}

export function useClosetWearStatsQuery(enabled: boolean) {
  return useQuery({
    queryKey: CLOSET_QUERY_KEYS.wearStats,
    queryFn: fetchWearStats,
    enabled,
  });
}

export function useRecordClosetWearMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (vars: { itemSource: ClosetWearSource; itemRefId: number }) =>
      recordClosetWear(vars.itemSource, vars.itemRefId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: CLOSET_QUERY_KEYS.wearStats });
    },
  });
}

export function useClosetCalendarQuery(from: string, to: string, enabled: boolean) {
  return useQuery({
    queryKey: CLOSET_QUERY_KEYS.calendar(from, to),
    queryFn: () => fetchClosetCalendar(from, to),
    enabled: enabled && Boolean(from) && Boolean(to),
  });
}

export function useCreateCalendarEntryMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateCalendarEntryRequest) => createCalendarEntry(payload),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: CLOSET_QUERY_KEYS.calendarRoot });
    },
  });
}

export function useToggleCalendarWornMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (vars: { id: number; worn: boolean }) =>
      toggleCalendarWorn(vars.id, vars.worn),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: CLOSET_QUERY_KEYS.calendarRoot });
    },
  });
}

export function useDeleteCalendarEntryMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => deleteCalendarEntry(id),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: CLOSET_QUERY_KEYS.calendarRoot });
    },
  });
}
