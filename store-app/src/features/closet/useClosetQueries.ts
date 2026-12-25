import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { addClosetItem, deleteClosetItem, fetchClosetOverview } from "./closetApi";
import type { CreateClosetItemRequest } from "./types";

export const CLOSET_QUERY_KEYS = {
  overview: ["closet", "overview"] as const,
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
    },
  });
}
