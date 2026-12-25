import { apiClient } from "@/lib/apiClient";
import type { WishlistItem } from "./types";

export function fetchWishlist(): Promise<WishlistItem[]> {
  return apiClient.get<WishlistItem[]>("/api/v1/wishlist");
}

export function addToWishlist(productId: number): Promise<WishlistItem | undefined> {
  return apiClient.post<WishlistItem | undefined>(`/api/v1/wishlist/${productId}`);
}

export function removeFromWishlist(productId: number): Promise<void> {
  return apiClient.delete<void>(`/api/v1/wishlist/${productId}`);
}
