import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  createLookbook,
  deleteLookbook,
  fetchMyLookbooks,
  fetchSharedLookbook,
} from "./lookbookApi";
import type { CreateLookbookRequest } from "./types";

export const LOOKBOOK_QUERY_KEYS = {
  mine: ["lookbook", "mine"] as const,
  shared: (shareSlug: string) => ["lookbook", "shared", shareSlug] as const,
};

export function useMyLookbooksQuery(enabled: boolean) {
  return useQuery({
    queryKey: LOOKBOOK_QUERY_KEYS.mine,
    queryFn: fetchMyLookbooks,
    enabled,
  });
}

export function useSharedLookbookQuery(shareSlug: string | undefined) {
  return useQuery({
    queryKey: LOOKBOOK_QUERY_KEYS.shared(shareSlug ?? ""),
    queryFn: () => fetchSharedLookbook(shareSlug ?? ""),
    enabled: Boolean(shareSlug),
  });
}

export function useCreateLookbookMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: CreateLookbookRequest) => createLookbook(body),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: LOOKBOOK_QUERY_KEYS.mine });
    },
  });
}

export function useDeleteLookbookMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => deleteLookbook(id),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: LOOKBOOK_QUERY_KEYS.mine });
    },
  });
}
