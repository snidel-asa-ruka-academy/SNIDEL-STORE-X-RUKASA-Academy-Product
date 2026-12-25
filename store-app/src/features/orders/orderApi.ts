import { apiClient } from "@/lib/apiClient";
import type {
  CancelOrderRequest,
  GuestOrderLookupRequest,
  Order,
  OrderStatus,
  OrderSummary,
  PaymentStatusResponse,
  PlaceGuestOrderRequest,
  PlaceOrderRequest,
  PlaceOrderResponse,
  UpdateShippingAddressRequest,
} from "@/types/api";
import type { PageResponse } from "@/types/pagination";

export const orderApi = {
  placeOrder: (body: PlaceOrderRequest, idempotencyKey: string) =>
    apiClient.post<PlaceOrderResponse>("/api/v1/orders", body, {
      idempotencyKey,
    }),

  placeGuestOrder: (body: PlaceGuestOrderRequest, idempotencyKey: string) =>
    apiClient.post<PlaceOrderResponse>("/api/v1/orders/guest", body, {
      skipAuth: true,
      idempotencyKey,
    }),

  lookupGuestOrder: (body: GuestOrderLookupRequest) =>
    apiClient.post<Order>("/api/v1/orders/guest/lookup", body, {
      skipAuth: true,
    }),

  listOrders: (params?: { status?: OrderStatus; page?: number; size?: number }) => {
    const search = new URLSearchParams();
    if (params?.status) search.set("status", params.status);
    if (params?.page !== undefined) search.set("page", String(params.page));
    if (params?.size !== undefined) search.set("size", String(params.size));
    const qs = search.toString();
    return apiClient.get<PageResponse<OrderSummary>>(
      `/api/v1/orders${qs ? `?${qs}` : ""}`,
    );
  },

  getOrderDetail: (orderCode: string) =>
    apiClient.get<Order>(`/api/v1/orders/${encodeURIComponent(orderCode)}`),

  cancelOrder: (orderCode: string, body?: CancelOrderRequest) =>
    apiClient.post<Order>(
      `/api/v1/orders/${encodeURIComponent(orderCode)}/cancel`,
      body ?? {},
    ),

  updateShippingAddress: (orderCode: string, payload: UpdateShippingAddressRequest) =>
    apiClient.patch<Order>(
      `/api/v1/orders/${encodeURIComponent(orderCode)}/shipping-address`,
      payload,
    ),

  retryPayment: (orderCode: string) =>
    apiClient.post<PlaceOrderResponse>(
      `/api/v1/orders/${encodeURIComponent(orderCode)}/payment/retry`,
      {},
    ),

  getPaymentStatus: (orderCode: string) =>
    apiClient.get<PaymentStatusResponse>(
      `/api/v1/payments/${encodeURIComponent(orderCode)}/status`,
    ),
};
