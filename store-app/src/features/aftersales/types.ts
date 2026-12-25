export type ReturnRequestType = "EXCHANGE_SIZE" | "RETURN_REFUND" | "DEFECT_REPORT";

export type ReturnRequestStatus = "PENDING" | "APPROVED" | "REJECTED" | "COMPLETED";

export interface CreateReturnRequestPayload {
  orderCode: string;
  orderItemId?: number;
  productName: string;
  currentSize?: string | null;
  requestedType: ReturnRequestType;
  requestedSize?: string | null;
  reason: string;
  contactEmail?: string;
  contactPhone?: string;
  evidenceImageUrl?: string;
}

export interface ReturnRequestResponse {
  id: number;
  orderId: number;
  orderCode: string;
  orderItemId?: number | null;
  productName: string;
  currentSize?: string | null;
  requestedType: ReturnRequestType;
  requestedSize?: string | null;
  reason: string;
  contactEmail?: string | null;
  contactPhone?: string | null;
  evidenceImageUrl?: string | null;
  requestedSizeInStock?: boolean | null;
  requestedSizeStockCount?: number | null;
  status: ReturnRequestStatus;
  adminNote?: string | null;
  createdAt: string;
  updatedAt: string;
}
