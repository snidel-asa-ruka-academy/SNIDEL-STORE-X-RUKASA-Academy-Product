export type VoiceRole = "user" | "assistant";

export interface VoiceHistoryMessage {
  role: VoiceRole;
  content: string;
}

export interface VoiceMessage extends VoiceHistoryMessage {
  id: string;
  sttProvider?: string;
  createdAt: string;
  products?: VoiceProductCard[];
  action?: VoiceAction;
  outfit?: VoiceOutfitCard;
  comparison?: VoiceComparisonCard;
}

export interface VoiceProductCard { id: number; name: string; slug: string; editionCode?: string | null; basePrice: number; primaryImageUrl?: string | null; inStock: boolean; }
export interface VoiceOutfitItemVariant { variantId: number; sku: string; colorName: string; colorHex?: string | null; size: string; price: number; stock: number; }
export interface VoiceOutfitItem { productId: number; slug: string; productName: string; basePrice: number; imageUrl?: string | null; selectedVariantId: number; variants: VoiceOutfitItemVariant[]; }
export interface VoiceOutfitCard { title: string; reason: string; items: VoiceOutfitItem[]; }
export interface VoiceComparisonItem { slug: string; name: string; editionCode?: string | null; basePrice: number; primaryImageUrl?: string | null; inStock: boolean; highlight?: string | null; }
export interface VoiceComparisonCard { title: string; items: VoiceComparisonItem[]; }
export interface VoiceOpenProductAction { type: "OPEN_PRODUCT"; slug: string; productName: string; }
export interface VoiceAddToCartAction { type: "ADD_TO_CART"; slug: string; productId: number; productName: string; variantId: number; sku: string; colorName: string; colorHex?: string | null; size: string; imageUrl?: string | null; unitPrice: number; quantity: number; availableStock: number; }
export interface VoiceFilterCatalogAction {
  type: "FILTER_CATALOG";
  editionCode?: string | null;
  categorySlug?: string | null;
  maxPrice?: number | null;
  size?: string | null;
  sort?: string | null;
  searchQuery?: string | null;
}
export type VoiceAction = VoiceOpenProductAction | VoiceAddToCartAction | VoiceFilterCatalogAction;
export interface VoiceActionFeedback { kind: "success" | "error"; text: string; slug?: string; canViewCart?: boolean; }
export interface VoiceOutfitCartResult { ok: boolean; addedCount: number; totalCount: number; message: string; }
export type VoiceImageSource = "library" | "camera";

export interface VoiceStatusResponse {
  enabled: boolean;
  sttConfigured: boolean;
  llmConfigured: boolean;
  ttsConfigured: boolean;
  providers: {
    sttPrimary: string | null;
    sttFallback: string | null;
    llm: string | null;
    tts: string | null;
  };
}

export type VoiceStylistState = "idle" | "recording" | "processing" | "speaking" | "error";

export interface VoiceTurnResult {
  audioBlob?: Blob;
  audioBytes?: Uint8Array;
  userText: string;
  replyText: string;
  sttProvider?: string;
  products?: VoiceProductCard[];
  action?: VoiceAction;
  outfit?: VoiceOutfitCard;
  comparison?: VoiceComparisonCard;
}
