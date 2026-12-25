export type LookbookEditionCode = "1023" | "1201";

export interface LookbookItemResponse {
  productId: number;
  slug: string;
  name: string;
  basePrice: number;
  editionCode: string | null;
  editLabel: string | null;
  primaryImageUrl: string | null;
  note: string | null;
  displayOrder: number;
}

export interface LookbookResponse {
  id: number;
  shareSlug: string;
  title: string;
  description: string | null;
  editionCode: string | null;
  creatorName: string;
  viewCount: number;
  isPublic: boolean;
  items: LookbookItemResponse[];
  totalPrice: number;
  createdAt: string;
}

export interface CreateLookbookRequest {
  title: string;
  description?: string | null;
  editionCode?: LookbookEditionCode | null;
  productIds: number[];
  notes?: Record<string, string> | null;
}
