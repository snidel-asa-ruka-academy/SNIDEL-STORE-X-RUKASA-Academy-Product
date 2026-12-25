import { useQuery } from "@tanstack/react-query";
import { voucherApi } from "./voucherApi";

export const VOUCHER_QUERY_KEYS = {
  active: (subtotal: number) => ["vouchers", "active", subtotal] as const,
  preview: (code: string, subtotal: number, shippingFee: number) =>
    ["vouchers", "preview", code, subtotal, shippingFee] as const,
};

export function useActiveVouchersQuery(subtotal: number, enabled = true) {
  return useQuery({
    queryKey: VOUCHER_QUERY_KEYS.active(subtotal),
    queryFn: () => voucherApi.listActive(subtotal),
    enabled: enabled && subtotal > 0,
    staleTime: 60_000,
  });
}

export function useVoucherPreviewQuery(
  code: string,
  subtotal: number,
  shippingFee: number,
  enabled = true,
) {
  const normalizedCode = code.trim();
  return useQuery({
    queryKey: VOUCHER_QUERY_KEYS.preview(normalizedCode, subtotal, shippingFee),
    queryFn: () =>
      voucherApi.preview({
        code: normalizedCode,
        subtotal,
        shippingFee,
      }),
    enabled: enabled && normalizedCode.length > 0 && subtotal > 0,
    staleTime: 60_000,
    retry: false,
  });
}
