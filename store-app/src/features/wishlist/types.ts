export interface WishlistItem {
  id: number;
  productId: number;
  slug: string;
  name: string;
  basePrice: number;
  primaryImageUrl?: string | null;
  editionCode?: string | null;
  createdAt: string;
}
