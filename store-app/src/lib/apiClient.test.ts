import { createApiClient } from "./apiClient";
import { ApiError } from "@/types/problemDetail";
import type { PageResponse } from "@/types/pagination";

function createJsonResponse(body: unknown, status: number, contentType = "application/problem+json") {
  return {
    ok: status >= 200 && status < 300,
    status,
    headers: new Headers({ "content-type": contentType }),
    json: async () => body,
  } as Response;
}

describe("createApiClient", () => {
  it("attaches bearer token and returns OpenAPI PageResponse<T> on 200", async () => {
    const pageBody: PageResponse<{ id: number; name: string }> = {
      items: [{ id: 1, name: "Napoleon Gobelin Duo" }],
      meta: {
        page: 0,
        size: 12,
        totalElements: 1,
        totalPages: 1,
        hasNext: false,
      },
    };
    const fetchMock = jest.fn(async () =>
      createJsonResponse(pageBody, 200, "application/json"),
    );

    const client = createApiClient({
      baseUrl: "https://api.example.com/",
      getToken: async () => "firebase-jwt-123",
      fetchFn: fetchMock,
    });

    const data = await client.get<PageResponse<{ id: number; name: string }>>("/api/v1/products");
    expect(data.items).toHaveLength(1);
    expect(data.meta.hasNext).toBe(false);
    expect(fetchMock).toHaveBeenCalledTimes(1);

    const [calledUrl, calledInit] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect(calledUrl).toBe("https://api.example.com/api/v1/products");
    expect((calledInit.headers as Headers).get("Authorization")).toBe("Bearer firebase-jwt-123");
  });

  it("attaches Idempotency-Key header when provided", async () => {
    const fetchMock = jest.fn(async () =>
      createJsonResponse({ orderCode: "SO-2026-000123" }, 201, "application/json"),
    );

    const client = createApiClient({
      baseUrl: "https://api.example.com",
      getToken: async () => "firebase-jwt-123",
      fetchFn: fetchMock,
    });

    await client.post("/api/v1/orders", { paymentMethod: "COD" }, { idempotencyKey: "uuid-v4-key" });
    const [, calledInit] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
    expect((calledInit.headers as Headers).get("Idempotency-Key")).toBe("uuid-v4-key");
  });

  it("parses 400 ProblemDetail with field error", async () => {
    const fetchMock = jest.fn(async () =>
      createJsonResponse(
        {
          title: "Dữ liệu không hợp lệ",
          status: 400,
          detail: "Số lượng phải từ 1 đến 20.",
          field: "quantity",
          code: "VALIDATION_ERROR",
        },
        400,
      ),
    );

    const client = createApiClient({
      baseUrl: "https://api.example.com",
      getToken: async () => null,
      fetchFn: fetchMock,
    });

    await expect(client.post("/api/v1/cart/items", { quantity: 99 })).rejects.toMatchObject({
      name: "ApiError",
      status: 400,
      detail: "Số lượng phải từ 1 đến 20.",
      field: "quantity",
      code: "VALIDATION_ERROR",
    });
  });

  it("refreshes Firebase token and retries once on 401 before succeeding", async () => {
    const onUnauthorized = jest.fn();
    const getToken = jest.fn(async (forceRefresh?: boolean) =>
      forceRefresh ? "fresh-token" : "stale-token",
    );
    const fetchMock = jest
      .fn()
      .mockResolvedValueOnce(
        createJsonResponse({ title: "Chưa xác thực", status: 401, detail: "Token hết hạn" }, 401),
      )
      .mockResolvedValueOnce(createJsonResponse({ id: 1, role: "CUSTOMER" }, 200, "application/json"));

    const client = createApiClient({
      baseUrl: "https://api.example.com",
      getToken,
      onUnauthorized,
      fetchFn: fetchMock,
    });

    const profile = await client.get<{ id: number; role: string }>("/api/v1/me");
    expect(profile).toEqual({ id: 1, role: "CUSTOMER" });
    expect(getToken).toHaveBeenCalledTimes(2);
    expect(getToken).toHaveBeenNthCalledWith(1, false);
    expect(getToken).toHaveBeenNthCalledWith(2, true);
    expect(fetchMock).toHaveBeenCalledTimes(2);
    const [, retryInit] = fetchMock.mock.calls[1] as unknown as [string, RequestInit];
    expect((retryInit.headers as Headers).get("Authorization")).toBe("Bearer fresh-token");
    expect(onUnauthorized).not.toHaveBeenCalled();
  });

  it("invokes onUnauthorized when 401 persists after token refresh", async () => {
    const onUnauthorized = jest.fn();
    const fetchMock = jest.fn(async () =>
      createJsonResponse({ title: "Chưa xác thực", status: 401, detail: "Token hết hạn" }, 401),
    );

    const client = createApiClient({
      baseUrl: "https://api.example.com",
      getToken: async () => "expired",
      onUnauthorized,
      fetchFn: fetchMock,
    });

    await expect(client.get("/api/v1/me")).rejects.toBeInstanceOf(ApiError);
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("maps 403, 409, and 423 ACCOUNT_LOCKED with callbacks", async () => {
    const onAccountLocked = jest.fn();
    const statusCases = [
      { status: 403, expectedSubstr: "không có quyền" },
      { status: 409, expectedSubstr: "tồn kho" },
      {
        status: 423,
        body: { status: 423, title: "Tài khoản bị khóa", code: "ACCOUNT_LOCKED", detail: "Tài khoản của bạn đã bị khóa." },
        expectedSubstr: "bị khóa",
      },
    ];

    for (const item of statusCases) {
      const fetchMock = jest.fn(async () =>
        createJsonResponse(item.body ?? { status: item.status, title: "Error" }, item.status),
      );
      const client = createApiClient({
        baseUrl: "https://api.example.com",
        getToken: async () => null,
        onAccountLocked,
        fetchFn: fetchMock,
      });

      try {
        await client.get("/api/v1/test");
        throw new Error("Expected ApiError");
      } catch (err) {
        expect(err).toBeInstanceOf(ApiError);
        const apiErr = err as ApiError;
        expect(apiErr.status).toBe(item.status);
        expect(apiErr.detail).toContain(item.expectedSubstr);
      }
    }

    expect(onAccountLocked).toHaveBeenCalledTimes(1);
  });
});
