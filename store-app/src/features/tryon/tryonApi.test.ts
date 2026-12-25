import { buildPassportUrl, inferTryOnImageType, submitTryOn, validateTryOnImage } from "./tryonApi";

jest.mock("expo-file-system", () => ({
  File: jest.fn().mockImplementation((uri: string) => ({
    uri,
    name: "person.jpg",
    type: "image/jpeg",
    bytes: jest.fn().mockResolvedValue(new Uint8Array([1, 2, 3])),
  })),
}));

describe("tryonApi helpers", () => {
  afterEach(() => jest.restoreAllMocks());

  it("validates image type, size and empty files", () => {
    expect(validateTryOnImage({ uri: "file:///a.jpg", mimeType: "image/jpg", size: 100 })).toBeUndefined();
    expect(validateTryOnImage({ uri: "file:///a.gif", mimeType: "image/gif", size: 100 })).toContain("JPG");
    expect(validateTryOnImage({ uri: "file:///a.jpg", mimeType: "image/jpeg", size: 6 * 1024 * 1024 })).toContain("5 MB");
    expect(validateTryOnImage({ uri: "file:///a.jpg", mimeType: "image/jpeg", size: 0 })).toContain("rỗng");
  });

  it("infers mime type from asset fields and extension", () => {
    expect(inferTryOnImageType({ mimeType: "image/JPG", uri: "file:///a" })).toBe("image/jpeg");
    expect(inferTryOnImageType({ fileName: "look.webp", uri: "file:///a" })).toBe("image/webp");
    expect(inferTryOnImageType({ fileName: "look.png", uri: "file:///a" })).toBe("image/png");
    expect(inferTryOnImageType({ uri: "file:///a" })).toBe("image/jpeg");
  });

  it("builds the passport URL from the configured store web base", () => {
    expect(buildPassportUrl("ribbon-tweed-mini-dress")).toBe(
      "https://snidel-store-web.vercel.app/passport/ribbon-tweed-mini-dress",
    );
  });

  it("submits multipart personImage, productSlug and editionCode", async () => {
    const append = jest.spyOn(FormData.prototype, "append");
    const fetchMock = jest.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({ status: "FALLBACK_EDITORIAL", stylingCaption: "Gợi ý phối đồ" }),
        { status: 200, headers: { "content-type": "application/json" } },
      ),
    );
    await expect(
      submitTryOn({
        image: { uri: "file:///person.jpg", mimeType: "image/jpeg", size: 100 },
        productSlug: "ribbon-tweed-mini-dress",
        editionCode: "1201",
      }),
    ).resolves.toMatchObject({ status: "FALLBACK_EDITORIAL", stylingCaption: "Gợi ý phối đồ" });

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toContain("/api/v1/try-on");
    expect(init.method).toBe("POST");
    expect(init.body).toBeInstanceOf(FormData);
    expect(append.mock.calls.find(([name]) => name === "productSlug")?.[1]).toBe("ribbon-tweed-mini-dress");
    expect(append.mock.calls.find(([name]) => name === "editionCode")?.[1]).toBe("1201");
    const imagePart = append.mock.calls.find(([name]) => name === "personImage")?.[1] as unknown as {
      name: string;
      type: string;
      bytes?: () => Promise<Uint8Array>;
    };
    expect(imagePart).toMatchObject({ name: "tryon-person.jpg", type: "image/jpeg" });
    await expect(imagePart.bytes?.()).resolves.toEqual(new Uint8Array([1, 2, 3]));
  });

  it("maps 503 TRYON_NOT_CONFIGURED and 429 to ApiError", async () => {
    jest
      .spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({ status: 503, title: "Chưa cấu hình", detail: "Thiếu khóa", code: "TRYON_NOT_CONFIGURED" }),
          { status: 503, headers: { "content-type": "application/problem+json" } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ status: 429, code: "RATE_LIMITED" }), {
          status: 429,
          headers: { "content-type": "application/problem+json", "Retry-After": "12" },
        }),
      );
    await expect(
      submitTryOn({
        image: { uri: "file:///person.jpg", mimeType: "image/jpeg", size: 100 },
        productSlug: "x",
        editionCode: "1023",
      }),
    ).rejects.toMatchObject({ code: "TRYON_NOT_CONFIGURED", status: 503 });
    await expect(
      submitTryOn({
        image: { uri: "file:///person.jpg", mimeType: "image/jpeg", size: 100 },
        productSlug: "x",
      }),
    ).rejects.toMatchObject({ status: 429, retryAfterSeconds: 12 });
  });
});
