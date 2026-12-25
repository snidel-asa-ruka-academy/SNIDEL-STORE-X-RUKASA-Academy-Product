export interface ClosetItem {
  id: number;
  name: string;
  category: string;
  colorName: string | null;
  notes: string | null;
  imageUrl: string | null;
  createdAt: string;
}

export interface PurchasedClosetItem {
  productId: number;
  productName: string;
  productSlug: string;
  color: string | null;
  size: string | null;
  imageUrl: string | null;
  orderCode: string;
  purchasedAt: string;
}

export interface ClosetOverview {
  purchasedItems: PurchasedClosetItem[];
  customItems: ClosetItem[];
}

export interface CreateClosetItemRequest {
  name: string;
  category: string;
  colorName?: string | null;
  notes?: string | null;
  imageUrl?: string | null;
}
