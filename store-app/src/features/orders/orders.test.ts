import { useGuestCartStore } from "@/features/cart";
import { apiClient } from "@/lib/apiClient";
import { generateIdempotencyKey } from "@/lib/idempotency";
import type { UpdateShippingAddressRequest } from "@/types/api";
import { orderApi } from "./orderApi";
import { getOrderStatusMeta, getPaymentStatusMeta } from "./orderLabels";

jest.mock("@/lib/apiClient", () => ({
  apiClient: {
    get: jest.fn(),
    post: jest.fn(),
    patch: jest.fn(),
  },
}));

const mockPatch = apiClient.patch as jest.Mock;

describe("Orders, Idempotency & Guest Cart", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    useGuestCartStore.getState().clear();
  });

  it("generates distinct RFC 4122 UUIDv4 idempotency keys", () => {
    const k1 = generateIdempotencyKey();
    const k2 = generateIdempotencyKey();
    const uuidV4Regex =
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

    expect(k1).toMatch(uuidV4Regex);
    expect(k2).toMatch(uuidV4Regex);
    expect(k1).not.toBe(k2);
  });

  it("maps order and payment statuses to Vietnamese labels", () => {
    expect(getOrderStatusMeta("PENDING").label).toBe("Chờ xác nhận");
    expect(getOrderStatusMeta("SHIPPING").label).toBe("Đang giao");
    expect(getOrderStatusMeta("COMPLETED").label).toBe("Hoàn tất");
    expect(getPaymentStatusMeta("UNPAID").label).toBe("Chưa thanh toán");
    expect(getPaymentStatusMeta("PAID").label).toBe("Đã thanh toán");
  });

  it("accumulates guest cart items respecting availableStock and max 20", () => {
    const store = useGuestCartStore.getState();
    store.addItem({
      variantId: 201,
      productId: 2,
      productName: "Ribbon Tweed Mini Dress",
      productSlug: "ribbon-tweed-mini-dress",
      sku: "SN-1023-RTD-BLS-S",
      colorName: "Blush",
      colorHex: "#EBC8CF",
      size: "S",
      unitPrice: 2890000,
      quantity: 2,
      availableStock: 3,
    });
    store.addItem({
      variantId: 201,
      productId: 2,
      productName: "Ribbon Tweed Mini Dress",
      productSlug: "ribbon-tweed-mini-dress",
      sku: "SN-1023-RTD-BLS-S",
      colorName: "Blush",
      colorHex: "#EBC8CF",
      size: "S",
      unitPrice: 2890000,
      quantity: 5,
      availableStock: 3,
    });

    expect(useGuestCartStore.getState().items).toHaveLength(1);
    expect(useGuestCartStore.getState().items[0].quantity).toBe(3);

    useGuestCartStore.getState().updateQuantity(201, 0);
    expect(useGuestCartStore.getState().items[0].quantity).toBe(1);

    useGuestCartStore.getState().removeItem(201);
    expect(useGuestCartStore.getState().items).toHaveLength(0);
  });

  it("updates shipping address via PATCH with encoded orderCode and payload", async () => {
    const updatedOrder = { orderCode: "ORD/2026 01&x" };
    mockPatch.mockResolvedValue(updatedOrder);
    const payload: UpdateShippingAddressRequest = {
      recipientName: "Nguyen Van A",
      recipientPhone: "0901234567",
      shippingAddress: "123 Le Loi, Quan 1, TP.HCM",
      note: "Giao gio hanh chinh",
    };

    await expect(
      orderApi.updateShippingAddress("ORD/2026 01&x", payload),
    ).resolves.toBe(updatedOrder);

    expect(mockPatch).toHaveBeenCalledTimes(1);
    expect(mockPatch).toHaveBeenCalledWith(
      `/api/v1/orders/${encodeURIComponent("ORD/2026 01&x")}/shipping-address`,
      payload,
    );
    const [url] = mockPatch.mock.calls[0] as [string];
    expect(url).toBe("/api/v1/orders/ORD%2F2026%2001%26x/shipping-address");
  });

  it("propagates errors from updateShippingAddress", async () => {
    const error = { status: 409, code: "ORDER_NOT_EDITABLE", title: "Conflict" };
    mockPatch.mockRejectedValue(error);
    const payload: UpdateShippingAddressRequest = {
      recipientName: "Nguyen Van A",
      recipientPhone: "0901234567",
      shippingAddress: "123 Le Loi, Quan 1, TP.HCM",
    };

    await expect(orderApi.updateShippingAddress("ORD-1", payload)).rejects.toBe(error);
    expect(mockPatch).toHaveBeenCalledWith(
      "/api/v1/orders/ORD-1/shipping-address",
      payload,
    );
  });
});
