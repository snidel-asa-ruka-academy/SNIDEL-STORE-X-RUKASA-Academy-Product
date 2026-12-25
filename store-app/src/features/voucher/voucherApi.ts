import { apiClient } from "@/lib/apiClient";
import { isApiError } from "@/types/problemDetail";
import type {
  ActiveVoucher,
  VoucherPreviewRequest,
  VoucherPreviewResponse,
} from "./types";

export const voucherApi = {
  listActive: (subtotal?: number) => {
    const qs =
      subtotal !== undefined ? `?subtotal=${encodeURIComponent(String(subtotal))}` : "";
    return apiClient.get<ActiveVoucher[]>(`/api/v1/vouchers/active${qs}`, {
      skipAuth: true,
    });
  },

  preview: (body: VoucherPreviewRequest) =>
    apiClient.post<VoucherPreviewResponse>("/api/v1/vouchers/preview", body, {
      skipAuth: true,
    }),
};

const VOUCHER_ERROR_MESSAGES: Record<string, string> = {
  VOUCHER_INVALID: "Mã giảm giá không hợp lệ hoặc đã hết hạn.",
  VOUCHER_NOT_FOUND: "Mã giảm giá không tồn tại.",
  VOUCHER_USAGE_LIMIT_REACHED: "Mã giảm giá đã hết lượt sử dụng.",
  VOUCHER_USER_LIMIT_REACHED:
    "Bạn đã sử dụng hết số lượt cho phép của mã giảm giá này.",
  VOUCHER_FIRST_ORDER_ONLY:
    "Mã giảm giá này chỉ áp dụng cho đơn hàng đầu tiên của bạn.",
  VOUCHER_UNAVAILABLE: "Chức năng mã giảm giá chưa sẵn sàng.",
  VALIDATION_ERROR: "Thông tin mã giảm giá không hợp lệ.",
};

/** Maps voucher API errors (400/404/409) to user-facing Vietnamese messages. */
export function resolveVoucherErrorMessage(error: unknown): string {
  if (!isApiError(error)) {
    return "Không thể kiểm tra mã giảm giá. Vui lòng thử lại.";
  }
  if (error.code && VOUCHER_ERROR_MESSAGES[error.code]) {
    return VOUCHER_ERROR_MESSAGES[error.code];
  }
  if (error.status === 409) {
    return "Mã giảm giá đã hết lượt sử dụng hoặc không còn hiệu lực.";
  }
  if (error.status === 400) {
    return "Mã giảm giá không hợp lệ hoặc không áp dụng được cho đơn hàng này.";
  }
  if (error.status === 404) {
    return "Mã giảm giá không tồn tại.";
  }
  if (error.status === 0) {
    return "Không thể kết nối đến máy chủ. Vui lòng kiểm tra mạng và thử lại.";
  }
  return error.detail || "Không thể kiểm tra mã giảm giá. Vui lòng thử lại.";
}

/**
 * Picks the best voucher to tease: the highest eligible discount, otherwise the
 * voucher closest to its minimum order threshold (smallest shortfall).
 */
export function pickTeaserVoucher(vouchers: ActiveVoucher[]): ActiveVoucher | null {
  if (vouchers.length === 0) {
    return null;
  }
  const eligible = vouchers.filter((voucher) => voucher.eligible);
  if (eligible.length > 0) {
    return [...eligible].sort(
      (a, b) => b.estimatedDiscount - a.estimatedDiscount,
    )[0];
  }
  return [...vouchers].sort((a, b) => a.shortfall - b.shortfall)[0];
}
