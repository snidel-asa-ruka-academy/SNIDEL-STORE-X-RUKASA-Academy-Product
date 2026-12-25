import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { CART_QUERY_KEYS } from "@/features/cart";
import type {
  CancelOrderRequest,
  GuestOrderLookupRequest,
  OrderStatus,
  PlaceGuestOrderRequest,
  PlaceOrderRequest,
  UpdateShippingAddressRequest,
} from "@/types/api";
import { orderApi } from "./orderApi";

export const ORDER_QUERY_KEYS = {
  list: (status?: OrderStatus) => ["orders", "list", status ?? "ALL"] as const,
  detail: (orderCode: string) => ["orders", "detail", orderCode] as const,
  paymentStatus: (orderCode: string) => ["payments", "status", orderCode] as const,
};

export function useOrdersQuery(enabled: boolean, status?: OrderStatus) {
  return useQuery({
    queryKey: ORDER_QUERY_KEYS.list(status),
    queryFn: () => orderApi.listOrders({ status, page: 0, size: 20 }),
    enabled,
  });
}

export function useOrderDetailQuery(orderCode: string | undefined, enabled: boolean) {
  return useQuery({
    queryKey: ORDER_QUERY_KEYS.detail(orderCode ?? ""),
    queryFn: () => orderApi.getOrderDetail(orderCode ?? ""),
    enabled: Boolean(orderCode) && enabled,
  });
}

export function usePaymentStatusQuery(orderCode: string | undefined, enabled: boolean) {
  return useQuery({
    queryKey: ORDER_QUERY_KEYS.paymentStatus(orderCode ?? ""),
    queryFn: () => orderApi.getPaymentStatus(orderCode ?? ""),
    enabled: Boolean(orderCode) && enabled,
  });
}

export function usePlaceOrderMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({
      body,
      idempotencyKey,
    }: {
      body: PlaceOrderRequest;
      idempotencyKey: string;
    }) => orderApi.placeOrder(body, idempotencyKey),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: CART_QUERY_KEYS.cart });
      void qc.invalidateQueries({ queryKey: ["orders"] });
    },
  });
}

export function usePlaceGuestOrderMutation() {
  return useMutation({
    mutationFn: ({
      body,
      idempotencyKey,
    }: {
      body: PlaceGuestOrderRequest;
      idempotencyKey: string;
    }) => orderApi.placeGuestOrder(body, idempotencyKey),
  });
}

export function useCancelOrderMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({
      orderCode,
      body,
    }: {
      orderCode: string;
      body?: CancelOrderRequest;
    }) => orderApi.cancelOrder(orderCode, body),
    onSuccess: (updatedOrder) => {
      qc.setQueryData(ORDER_QUERY_KEYS.detail(updatedOrder.orderCode), updatedOrder);
      void qc.invalidateQueries({ queryKey: ["orders", "list"] });
    },
  });
}

export function useRetryPaymentMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (orderCode: string) => orderApi.retryPayment(orderCode),
    onSuccess: (res) => {
      qc.setQueryData(ORDER_QUERY_KEYS.detail(res.order.orderCode), res.order);
      void qc.invalidateQueries({ queryKey: ["orders", "list"] });
    },
  });
}

export function useGuestLookupMutation() {
  return useMutation({
    mutationFn: (body: GuestOrderLookupRequest) => orderApi.lookupGuestOrder(body),
  });
}

export function useUpdateShippingAddressMutation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({
      orderCode,
      payload,
    }: {
      orderCode: string;
      payload: UpdateShippingAddressRequest;
    }) => orderApi.updateShippingAddress(orderCode, payload),
    onSuccess: (updatedOrder) => {
      qc.setQueryData(ORDER_QUERY_KEYS.detail(updatedOrder.orderCode), updatedOrder);
      void qc.invalidateQueries({ queryKey: ["orders", "list"] });
    },
  });
}
