import { apiClient } from "@/lib/apiClient";
import { DEMAND_QUERY_KEYS, fetchDemandSignals } from "./demandApi";

jest.mock("@/lib/apiClient", () => ({
  apiClient: {
    get: jest.fn(),
    post: jest.fn(),
    delete: jest.fn(),
  },
}));

const mockGet = apiClient.get as jest.Mock;

describe("demandApi", () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  it("encodes the product slug and calls the endpoint with skipAuth", async () => {
    mockGet.mockResolvedValue({
      productSlug: "vay/den & trang",
      waitingRestockCount: 3,
      wishlistCount: 8,
    });

    await expect(fetchDemandSignals("vay/den & trang")).resolves.toEqual({
      productSlug: "vay/den & trang",
      waitingRestockCount: 3,
      wishlistCount: 8,
    });
    expect(mockGet).toHaveBeenCalledTimes(1);
    expect(mockGet).toHaveBeenCalledWith(
      `/api/v1/products/${encodeURIComponent("vay/den & trang")}/demand-signals`,
      { skipAuth: true },
    );
  });

  it("keeps zero counts as-is", async () => {
    mockGet.mockResolvedValue({
      productSlug: "ribbon-tweed-mini-dress",
      waitingRestockCount: 0,
      wishlistCount: 0,
    });

    await expect(fetchDemandSignals("ribbon-tweed-mini-dress")).resolves.toEqual({
      productSlug: "ribbon-tweed-mini-dress",
      waitingRestockCount: 0,
      wishlistCount: 0,
    });
  });

  it("propagates errors from the api client", async () => {
    const error = { status: 500, code: "INTERNAL_ERROR", title: "Server error" };
    mockGet.mockRejectedValueOnce(error);

    await expect(fetchDemandSignals("ribbon-tweed-mini-dress")).rejects.toBe(error);
  });

  it("builds the demand signals query key", () => {
    expect(DEMAND_QUERY_KEYS.demandSignals("ribbon-tweed-mini-dress")).toEqual([
      "catalog",
      "demand-signals",
      "ribbon-tweed-mini-dress",
    ]);
  });
});
