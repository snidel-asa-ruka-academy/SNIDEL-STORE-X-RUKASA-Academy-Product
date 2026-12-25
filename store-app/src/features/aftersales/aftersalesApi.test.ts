import { apiClient } from "@/lib/apiClient";
import type { CreateReturnRequestPayload } from "./types";
import { aftersalesApi } from "./aftersalesApi";

jest.mock("@/lib/apiClient", () => ({
  apiClient: {
    get: jest.fn(),
    post: jest.fn(),
  },
}));

const mockGet = apiClient.get as jest.Mock;
const mockPost = apiClient.post as jest.Mock;

describe("aftersalesApi", () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  it("GETs order returns with URL-encoded orderCode", async () => {
    const returns = [{ id: 1, orderCode: "ORD/2026 01&x" }];
    mockGet.mockResolvedValue(returns);

    await expect(
      aftersalesApi.getOrderReturns("ORD/2026 01&x"),
    ).resolves.toBe(returns);

    expect(mockGet).toHaveBeenCalledTimes(1);
    const [url] = mockGet.mock.calls[0] as [string];
    expect(url).toBe("/api/v1/orders/ORD%2F2026%2001%26x/returns");
  });

  it("POSTs create return request to /api/v1/returns with the payload body", async () => {
    const created = { id: 7, status: "PENDING" };
    mockPost.mockResolvedValue(created);
    const payload: CreateReturnRequestPayload = {
      orderCode: "ORD-1",
      orderItemId: 42,
      productName: "Ribbon Tweed Mini Dress",
      currentSize: "S",
      requestedType: "EXCHANGE_SIZE",
      requestedSize: "M",
      reason: "Size không vừa, muốn đổi lên M.",
      contactEmail: "guest@example.com",
      contactPhone: "0901234567",
      evidenceImageUrl: "https://res.cloudinary.com/demo/proof.jpg",
    };

    await expect(aftersalesApi.createReturnRequest(payload)).resolves.toBe(created);

    expect(mockPost).toHaveBeenCalledTimes(1);
    const [url, body] = mockPost.mock.calls[0] as [string, unknown];
    expect(url).toBe("/api/v1/returns");
    expect(body).toBe(payload);
  });

  it("propagates API errors from createReturnRequest", async () => {
    const error = {
      status: 429,
      code: "RATE_LIMITED",
      title: "Too Many Requests",
      detail: "Bạn gửi yêu cầu quá nhanh. Vui lòng thử lại sau ít phút.",
    };
    mockPost.mockRejectedValue(error);

    await expect(
      aftersalesApi.createReturnRequest({
        orderCode: "ORD-1",
        productName: "Ribbon Tweed Mini Dress",
        requestedType: "RETURN_REFUND",
        reason: "Sản phẩm lỗi đường chỉ.",
      }),
    ).rejects.toBe(error);
    expect(mockPost).toHaveBeenCalledWith("/api/v1/returns", expect.any(Object));
  });
});
