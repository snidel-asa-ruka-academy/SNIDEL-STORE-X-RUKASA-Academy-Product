import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { addToWishlist, fetchWishlist, removeFromWishlist } from "./wishlistApi";

export const WISHLIST_QUERY_KEYS = {
  list: ["wishlist"] as const,
};

export function useWishlistQuery(enabled: boolean) {
  return useQuery({
    queryKey: WISHLIST_QUERY_KEYS.list,
    queryFn: fetchWishlist,
    enabled,
  });
}

export function useAddToWishlistMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (productId: number) => addToWishlist(productId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: WISHLIST_QUERY_KEYS.list });
    },
  });
}

export function useRemoveFromWishlistMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (productId: number) => removeFromWishlist(productId),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: WISHLIST_QUERY_KEYS.list });
    },
  });
}
