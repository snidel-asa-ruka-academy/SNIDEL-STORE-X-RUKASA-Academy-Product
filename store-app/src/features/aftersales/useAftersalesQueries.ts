import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { aftersalesApi } from "./aftersalesApi";
import type { CreateReturnRequestPayload } from "./types";

export const RETURN_QUERY_KEYS = {
  orderReturns: (orderCode: string) => ["returns", orderCode] as const,
};

export function useOrderReturnsQuery(
  orderCode: string | undefined,
  enabled: boolean,
) {
  return useQuery({
    queryKey: RETURN_QUERY_KEYS.orderReturns(orderCode ?? ""),
    queryFn: () => aftersalesApi.getOrderReturns(orderCode ?? ""),
    enabled: Boolean(orderCode) && enabled,
  });
}

export function useCreateReturnMutation(orderCode: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateReturnRequestPayload) =>
      aftersalesApi.createReturnRequest(payload),
    onSuccess: () => {
      void qc.invalidateQueries({
        queryKey: RETURN_QUERY_KEYS.orderReturns(orderCode),
      });
    },
  });
}
