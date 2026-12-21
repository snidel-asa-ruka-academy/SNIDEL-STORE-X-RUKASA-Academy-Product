import { decodeVoiceHeader, getVoiceStatus, sendVoiceAudio, sendVoiceAudioFile, sendVoiceText, trimVoiceHistory } from "./voiceApi";
import { Platform } from "react-native";

jest.mock("expo-file-system", () => ({
  File: jest.fn().mockImplementation((uri: string) => ({
    uri,
    name: "voice.m4a",
    type: "audio/mp4",
    bytes: jest.fn().mockResolvedValue(new Uint8Array([8, 9, 10])),
  })),
}));

describe("voiceApi helpers", () => {
  afterEach(() => jest.restoreAllMocks());

  it("decodes UTF-8, percent spaces, plus signs, and malformed values safely", () => {
    expect(decodeVoiceHeader("Xin%20ch%C3%A0o+Pharita")).toBe("Xin chào Pharita");
    expect(decodeVoiceHeader("L%E1%BB%97i%ZZ+nh%E1%BA%ADp")).toBe("L%E1%BB%97i%ZZ nh%E1%BA%ADp");
    expect(decodeVoiceHeader(null)).toBe("");
  });

  it("keeps only the newest six history messages", () => {
    const history = Array.from({ length: 8 }, (_, index) => ({ role: "user" as const, content: String(index) }));
    expect(trimVoiceHistory(history).map((message) => message.content)).toEqual(["2", "3", "4", "5", "6", "7"]);
  });

  it("loads voice status from the expected endpoint", async () => {
    const fetchMock = jest.spyOn(globalThis, "fetch").mockResolvedValue(new Response(JSON.stringify({
      enabled: true, sttConfigured: true, llmConfigured: true, ttsConfigured: true,
      providers: { sttPrimary: "deepgram", sttFallback: "cloudflare", llm: "gemini", tts: "elevenlabs" },
    }), { status: 200, headers: { "content-type": "application/json" } }));
    await expect(getVoiceStatus()).resolves.toMatchObject({ enabled: true, providers: { sttPrimary: "deepgram" } });
    expect(fetchMock.mock.calls[0]?.[0]).toContain("/api/v1/voice/status");
  });

  it("returns audio and decoded headers for audio and text turns", async () => {
    const fetchMock = jest.spyOn(globalThis, "fetch").mockImplementation(async () => new Response(new Blob(["audio"]), {
      status: 200,
      headers: { "X-User-Text": "T%C3%B4i+mu%E1%BB%91n", "X-Reply-Text": "Ch%C3%A0o%20b%E1%BA%A1n", "X-Voice-STT-Provider": "deepgram" },
    }));
    const audioResult = await sendVoiceAudio({ audioBlob: new Blob(["recording"]), history: [] });
    expect(audioResult).toMatchObject({ userText: "Tôi muốn", replyText: "Chào bạn", sttProvider: "deepgram" });
    const textResult = await sendVoiceText({ text: "Tư vấn", history: [] });
    expect(textResult.replyText).toBe("Chào bạn");
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("decodes URL encoded product cards and both voice actions", async () => {
    const products = encodeURIComponent(JSON.stringify([{ id: 7, name: "Áo len mùa đông", slug: "ao-len", editionCode: "1023", basePrice: 890000, primaryImageUrl: "https://img.test/a.jpg", inStock: true }]));
    const open = encodeURIComponent(JSON.stringify({ type: "OPEN_PRODUCT", slug: "ao-len", productName: "Áo len mùa đông" }));
    const add = encodeURIComponent(JSON.stringify({ type: "ADD_TO_CART", slug: "ao-len", productId: 7, productName: "Áo len mùa đông", variantId: 9, sku: "A-RED-S", colorName: "Đỏ", colorHex: "#aa0000", size: "S", imageUrl: null, unitPrice: 890000, quantity: 1, availableStock: 3 }));
    jest.spyOn(globalThis, "fetch").mockImplementation(async () => new Response(new Blob(["audio"]), { status: 200, headers: { "X-Voice-Products": products, "X-Voice-Action": open } }));
    await expect(sendVoiceText({ text: "áo len", history: [] })).resolves.toMatchObject({ products: [{ name: "Áo len mùa đông" }], action: { type: "OPEN_PRODUCT", productName: "Áo len mùa đông" } });
    jest.spyOn(globalThis, "fetch").mockImplementation(async () => new Response(new Blob(["audio"]), { status: 200, headers: { "X-Voice-Action": add } }));
    await expect(sendVoiceText({ text: "thêm", history: [] })).resolves.toMatchObject({ action: { type: "ADD_TO_CART", variantId: 9, colorName: "Đỏ" } });
  });

  it("ignores malformed and invalid voice action headers", async () => {
    jest.spyOn(globalThis, "fetch").mockResolvedValue(new Response(new Blob(["audio"]), { status: 200, headers: { "X-Voice-Products": "%7Bbad", "X-Voice-Action": encodeURIComponent(JSON.stringify({ type: "ADD_TO_CART", slug: "x", productName: "X" })) } }));
    await expect(sendVoiceText({ text: "test", history: [] })).resolves.toMatchObject({ products: undefined, action: undefined });
  });

  it("maps 429 retry details and 503 configuration errors to ApiError", async () => {
    jest.spyOn(globalThis, "fetch").mockResolvedValueOnce(new Response(JSON.stringify({ status: 429, title: "Quá nhiều yêu cầu", detail: "Thử lại sau", code: "RATE_LIMITED", retryAfterSeconds: 12 }), {
      status: 429, headers: { "content-type": "application/problem+json", "Retry-After": "12" },
    })).mockResolvedValueOnce(new Response(JSON.stringify({ status: 503, title: "Chưa cấu hình", detail: "Thiếu API key", code: "VOICE_NOT_CONFIGURED" }), {
      status: 503, headers: { "content-type": "application/problem+json" },
    }));
    await expect(sendVoiceText({ text: "Xin chào", history: [] })).rejects.toMatchObject({ code: "RATE_LIMITED", retryAfterSeconds: 12, status: 429 });
    await expect(sendVoiceText({ text: "Xin chào", history: [] })).rejects.toMatchObject({ code: "VOICE_NOT_CONFIGURED", status: 503 });
  });

  it("uploads native recording file parts and decodes UTF-8 response headers", async () => {
    const append = jest.spyOn(FormData.prototype, "append");
    const fetchMock = jest.spyOn(globalThis, "fetch").mockResolvedValue(new Response(new Uint8Array([1, 2]), {
      status: 200, headers: { "X-User-Text": "T%C3%B4i", "X-Reply-Text": "Ch%C3%A0o" },
    }));
    await expect(sendVoiceAudioFile({ uri: "file:///voice.m4a", history: [], editionCode: "1023" })).resolves.toMatchObject({ userText: "Tôi", replyText: "Chào" });
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toContain("/api/v1/voice/stylist");
    expect(init.method).toBe("POST");
    expect(init.body).toBeInstanceOf(FormData);
    const audioPart = append.mock.calls.find(([name]) => name === "audio")?.[1] as unknown as { name: string; type: string; bytes?: () => Promise<Uint8Array>; uri?: string };
    expect(audioPart).toMatchObject({ name: "voice.m4a", type: "audio/mp4" });
    expect(audioPart).not.toHaveProperty("uri");
    expect("bytes" in audioPart && typeof audioPart.bytes).toBe("function");
    await expect(audioPart.bytes?.()).resolves.toEqual(new Uint8Array([8, 9, 10]));
  });

  it("reads native response bytes without blob conversion", async () => {
    const originalPlatform = Platform.OS;
    Object.defineProperty(Platform, "OS", { configurable: true, value: "ios" });
    try {
      const arrayBuffer = jest.fn().mockResolvedValue(new Uint8Array([3, 4, 5]).buffer);
      const blob = jest.fn();
      jest.spyOn(globalThis, "fetch").mockResolvedValue({ ok: true, headers: new Headers(), arrayBuffer, blob } as unknown as Response);
      const result = await sendVoiceText({ text: "test", history: [] });
      expect(result.audioBytes).toEqual(new Uint8Array([3, 4, 5]));
      expect(result.audioBlob).toBeUndefined();
      expect(arrayBuffer).toHaveBeenCalled();
      expect(blob).not.toHaveBeenCalled();
    } finally {
      Object.defineProperty(Platform, "OS", { configurable: true, value: originalPlatform });
    }
  });

  it("maps native upload 429 and 503 responses to ApiError", async () => {
    jest.spyOn(globalThis, "fetch").mockResolvedValueOnce(new Response(JSON.stringify({ status: 429, code: "RATE_LIMITED", retryAfterSeconds: 8 }), { status: 429, headers: { "content-type": "application/problem+json" } })).mockResolvedValueOnce(new Response(JSON.stringify({ status: 503, code: "VOICE_NOT_CONFIGURED" }), { status: 503, headers: { "content-type": "application/problem+json" } }));
    await expect(sendVoiceAudioFile({ uri: "file:///v.m4a", history: [] })).rejects.toMatchObject({ code: "RATE_LIMITED", status: 429 });
    await expect(sendVoiceAudioFile({ uri: "file:///v.m4a", history: [] })).rejects.toMatchObject({ code: "VOICE_NOT_CONFIGURED", status: 503 });
  });
});
