import { apiClient } from "@/lib/apiClient";
import { ApiError } from "@/types/problemDetail";
import type { ActiveVoucher } from "./types";
import {
  pickTeaserVoucher,
  resolveVoucherErrorMessage,
  voucherApi,
} from "./voucherApi";

jest.mock("@/lib/apiClient", () => ({
  apiClient: {
    get: jest.fn(),
    post: jest.fn(),
  },
}));

const mockGet = apiClient.get as jest.Mock;
const mockPost = apiClient.post as jest.Mock;

function makeVoucher(overrides: Partial<ActiveVoucher>): ActiveVoucher {
  return {
    id: 1,
    code: "WELCOME10",
    title: "Giảm 10% tối đa 300.000₫",
    description: null,
    discountType: "PERCENT",
    discountValue: 10,
    maxDiscount: 300000,
    minOrderAmount: 0,
    perUserLimit: 1,
    firstOrderOnly: true,
    startsAt: null,
    expiresAt: null,
    eligible: true,
    estimatedDiscount: 0,
    shortfall: 0,
    ...overrides,
  };
}

describe("Voucher API & helpers", () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  it("fetches active vouchers with subtotal query and skipAuth", async () => {
    const vouchers = [makeVoucher({ eligible: true, estimatedDiscount: 300000 })];
    mockGet.mockResolvedValue(vouchers);

    await expect(voucherApi.listActive(1500000)).resolves.toBe(vouchers);

    expect(mockGet).toHaveBeenCalledTimes(1);
    expect(mockGet).toHaveBeenCalledWith(
      "/api/v1/vouchers/active?subtotal=1500000",
      { skipAuth: true },
    );
  });

  it("omits subtotal query when not provided", async () => {
    mockGet.mockResolvedValue([]);

    await voucherApi.listActive();

    expect(mockGet).toHaveBeenCalledWith("/api/v1/vouchers/active", {
      skipAuth: true,
    });
  });

  it("previews a voucher with code, subtotal and shipping fee via skipAuth", async () => {
    const response = {
      valid: true,
      code: "SNIDEL200",
      title: "Giảm 200.000₫",
      discountType: "FIXED" as const,
      discountAmount: 200000,
      shippingDiscount: 0,
      reason: null,
      minOrderAmount: 2000000,
      shortfall: 0,
    };
    mockPost.mockResolvedValue(response);

    await expect(
      voucherApi.preview({
        code: "SNIDEL200",
        subtotal: 2500000,
        shippingFee: 0,
      }),
    ).resolves.toBe(response);

    expect(mockPost).toHaveBeenCalledTimes(1);
    expect(mockPost).toHaveBeenCalledWith(
      "/api/v1/vouchers/preview",
      { code: "SNIDEL200", subtotal: 2500000, shippingFee: 0 },
      { skipAuth: true },
    );
  });

  it("propagates preview errors such as VOUCHER_NOT_FOUND", async () => {
    const error = new ApiError({
      status: 404,
      title: "Không tìm thấy",
      detail: "Mã giảm giá không tồn tại.",
      code: "VOUCHER_NOT_FOUND",
    });
    mockPost.mockRejectedValue(error);

    await expect(
      voucherApi.preview({ code: "NOPE", subtotal: 500000 }),
    ).rejects.toBe(error);
  });

  it("picks the highest eligible discount for the cart teaser", () => {
    const eligibleLow = makeVoucher({
      id: 1,
      code: "FREESHIP",
      discountType: "FREESHIP",
      eligible: true,
      estimatedDiscount: 0,
    });
    const eligibleBest = makeVoucher({
      id: 2,
      code: "WELCOME10",
      eligible: true,
      estimatedDiscount: 300000,
    });
    const upcoming = makeVoucher({
      id: 3,
      code: "SNIDEL200",
      eligible: false,
      shortfall: 400000,
    });

    expect(pickTeaserVoucher([eligibleLow, upcoming, eligibleBest])?.code).toBe(
      "WELCOME10",
    );
  });

  it("picks the closest upcoming voucher when none are eligible", () => {
    const far = makeVoucher({ id: 1, code: "FAR", eligible: false, shortfall: 900000 });
    const close = makeVoucher({ id: 2, code: "CLOSE", eligible: false, shortfall: 400000 });

    expect(pickTeaserVoucher([far, close])?.code).toBe("CLOSE");
    expect(pickTeaserVoucher([])).toBeNull();
  });

  it("maps voucher API error codes and statuses to Vietnamese messages", () => {
    const userLimit = new ApiError({
      status: 409,
      title: "Conflict",
      detail: "Bạn đã sử dụng hết số lượt cho phép của mã giảm giá này.",
      code: "VOUCHER_USER_LIMIT_REACHED",
    });
    const firstOrder = new ApiError({
      status: 400,
      title: "Bad Request",
      detail: "Mã giảm giá này chỉ áp dụng cho đơn hàng đầu tiên của bạn.",
      code: "VOUCHER_FIRST_ORDER_ONLY",
    });
    const generic400 = new ApiError({
      status: 400,
      title: "Bad Request",
      detail: "Đơn hàng chưa đủ giá trị tối thiểu.",
    });
    const generic409 = new ApiError({
      status: 409,
      title: "Conflict",
      detail: "Mã giảm giá đã hết lượt sử dụng.",
    });

    expect(resolveVoucherErrorMessage(userLimit)).toBe(
      "Bạn đã sử dụng hết số lượt cho phép của mã giảm giá này.",
    );
    expect(resolveVoucherErrorMessage(firstOrder)).toBe(
      "Mã giảm giá này chỉ áp dụng cho đơn hàng đầu tiên của bạn.",
    );
    expect(resolveVoucherErrorMessage(generic400)).toBe(
      "Mã giảm giá không hợp lệ hoặc không áp dụng được cho đơn hàng này.",
    );
    expect(resolveVoucherErrorMessage(generic409)).toBe(
      "Mã giảm giá đã hết lượt sử dụng hoặc không còn hiệu lực.",
    );
    expect(resolveVoucherErrorMessage(new Error("boom"))).toBe(
      "Không thể kiểm tra mã giảm giá. Vui lòng thử lại.",
    );
  });
});
