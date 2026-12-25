export type { WishlistItem } from "./types";
export { addToWishlist, fetchWishlist, removeFromWishlist } from "./wishlistApi";
export {
  WISHLIST_QUERY_KEYS,
  useAddToWishlistMutation,
  useRemoveFromWishlistMutation,
  useWishlistQuery,
} from "./useWishlistQueries";
