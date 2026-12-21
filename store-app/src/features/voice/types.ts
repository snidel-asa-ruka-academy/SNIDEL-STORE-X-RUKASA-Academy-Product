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
}

export interface VoiceProductCard { id: number; name: string; slug: string; editionCode?: string | null; basePrice: number; primaryImageUrl?: string | null; inStock: boolean; }
export interface VoiceOpenProductAction { type: "OPEN_PRODUCT"; slug: string; productName: string; }
export interface VoiceAddToCartAction { type: "ADD_TO_CART"; slug: string; productId: number; productName: string; variantId: number; sku: string; colorName: string; colorHex?: string | null; size: string; imageUrl?: string | null; unitPrice: number; quantity: number; availableStock: number; }
export type VoiceAction = VoiceOpenProductAction | VoiceAddToCartAction;
export interface VoiceActionFeedback { kind: "success" | "error"; text: string; slug?: string; canViewCart?: boolean; }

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
}
