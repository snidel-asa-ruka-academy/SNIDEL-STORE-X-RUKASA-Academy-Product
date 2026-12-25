export type DiscountType = "PERCENT" | "FIXED" | "FREESHIP";

export interface ActiveVoucher {
  id: number;
  code: string;
  title: string;
  description?: string | null;
  discountType: DiscountType;
  discountValue: number;
  maxDiscount?: number | null;
  minOrderAmount: number;
  perUserLimit?: number | null;
  firstOrderOnly: boolean;
  startsAt?: string | null;
  expiresAt?: string | null;
  eligible: boolean;
  estimatedDiscount: number;
  shortfall: number;
}

export interface VoucherPreviewRequest {
  code: string;
  subtotal: number;
  shippingFee?: number;
}

export interface VoucherPreviewResponse {
  valid: boolean;
  code: string;
  title: string;
  discountType: DiscountType;
  discountAmount: number;
  shippingDiscount: number;
  reason?: string | null;
  minOrderAmount: number;
  shortfall: number;
}
