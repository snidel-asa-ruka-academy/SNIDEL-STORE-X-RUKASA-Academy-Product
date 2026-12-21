import { decodeVoiceHeader, getVoiceStatus, sendVoiceAudio, sendVoiceText, trimVoiceHistory } from "./voiceApi";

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

  it("maps 429 retry details and 503 configuration errors to ApiError", async () => {
    jest.spyOn(globalThis, "fetch").mockResolvedValueOnce(new Response(JSON.stringify({ status: 429, title: "Quá nhiều yêu cầu", detail: "Thử lại sau", code: "RATE_LIMITED", retryAfterSeconds: 12 }), {
      status: 429, headers: { "content-type": "application/problem+json", "Retry-After": "12" },
    })).mockResolvedValueOnce(new Response(JSON.stringify({ status: 503, title: "Chưa cấu hình", detail: "Thiếu API key", code: "VOICE_NOT_CONFIGURED" }), {
      status: 503, headers: { "content-type": "application/problem+json" },
    }));
    await expect(sendVoiceText({ text: "Xin chào", history: [] })).rejects.toMatchObject({ code: "RATE_LIMITED", retryAfterSeconds: 12, status: 429 });
    await expect(sendVoiceText({ text: "Xin chào", history: [] })).rejects.toMatchObject({ code: "VOICE_NOT_CONFIGURED", status: 503 });
  });
});
