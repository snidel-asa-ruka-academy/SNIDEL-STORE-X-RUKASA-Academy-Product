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

export type ClosetWearSource = "CUSTOM" | "PURCHASED";

export interface ClosetWearStat {
  itemSource: ClosetWearSource;
  itemRefId: number;
  wearCount: number;
  lastWornAt: string | null;
  costPerWear: number;
}

export interface RecordClosetWearRequest {
  itemSource: ClosetWearSource;
  itemRefId: number;
}

export interface OutfitCalendarEntry {
  id: number;
  plannedDate: string;
  title: string;
  occasion: string;
  weatherSummary: string;
  itemsJson: string | null;
  worn: boolean;
}

export interface CreateCalendarEntryRequest {
  plannedDate: string;
  title: string;
  occasion?: string;
  weatherSummary?: string;
  itemsJson?: string;
}

export interface CreateCalendarEntryResponse {
  created: boolean;
  plannedDate: string;
}

export interface ToggleCalendarWornResponse {
  id: number;
  worn: boolean;
}
