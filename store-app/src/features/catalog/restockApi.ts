import { apiClient } from "@/lib/apiClient";

export interface RestockSubscription {
  id: number;
  productId: number;
  variantId: number;
  email: string;
  status: "PENDING" | "NOTIFIED" | "CANCELLED" | string;
  createdAt: string;
  notifiedAt: string | null;
}

export interface SubscribeRestockAlertInput {
  variantId: number;
  email: string;
}

/** Registers an out-of-stock alert; backend is idempotent per (variantId, email). */
export function subscribeRestockAlert({
  variantId,
  email,
}: SubscribeRestockAlertInput): Promise<RestockSubscription> {
  return apiClient.post<RestockSubscription>(
    "/api/v1/restock-subscriptions",
    { variantId, email: email.trim() },
    { skipAuth: true },
  );
}
