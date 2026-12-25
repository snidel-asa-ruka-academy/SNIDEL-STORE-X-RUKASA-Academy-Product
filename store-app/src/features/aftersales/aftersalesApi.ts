import { apiClient } from "@/lib/apiClient";
import type {
  CreateReturnRequestPayload,
  ReturnRequestResponse,
} from "./types";

export const aftersalesApi = {
  getOrderReturns: (orderCode: string) =>
    apiClient.get<ReturnRequestResponse[]>(
      `/api/v1/orders/${encodeURIComponent(orderCode)}/returns`,
    ),

  createReturnRequest: (payload: CreateReturnRequestPayload) =>
    apiClient.post<ReturnRequestResponse>("/api/v1/returns", payload),
};
