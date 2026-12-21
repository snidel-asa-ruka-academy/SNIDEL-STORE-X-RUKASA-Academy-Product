import { ApiError, type ProblemDetail } from "@/types/problemDetail";
import { Platform } from "react-native";
import { File } from "expo-file-system";
import type { VoiceHistoryMessage, VoiceStatusResponse, VoiceTurnResult } from "./types";

const baseUrl = (
  process.env.EXPO_PUBLIC_API_BASE_URL ??
  process.env.EXPO_PUBLIC_API_URL ??
  "https://snidel-store-api.onrender.com"
).replace(/\/+$/, "");

export function decodeVoiceHeader(raw: string | null): string {
  if (raw === null) return "";
  try {
    return decodeURIComponent(raw.replace(/\+/g, "%20"));
  } catch {
    return raw.replace(/\+/g, " ");
  }
}

export function trimVoiceHistory(
  messages: VoiceHistoryMessage[],
  maxItems = 6,
): VoiceHistoryMessage[] {
  return messages.slice(-Math.max(0, maxItems));
}

interface VoiceRequestOptions {
  history: VoiceHistoryMessage[];
  editionCode?: string;
  signal?: AbortSignal;
}

function fallbackProblem(status: number, retryAfterSeconds?: number): ProblemDetail {
  return {
    status,
    title: status === 503 ? "Dịch vụ chưa sẵn sàng" : "Yêu cầu không thành công",
    detail:
      status === 429
        ? `Bạn đã gửi hơi nhiều yêu cầu. Vui lòng thử lại sau${retryAfterSeconds ? ` ${retryAfterSeconds} giây` : ""}.`
        : status === 503
          ? "Trợ lý giọng nói hiện chưa được cấu hình đầy đủ."
          : "Không thể xử lý yêu cầu. Vui lòng thử lại.",
    retryAfterSeconds,
  };
}

async function throwVoiceError(response: Response): Promise<never> {
  let raw: unknown;
  try {
    raw = await response.json();
  } catch {
    raw = null;
  }
  const record = typeof raw === "object" && raw !== null ? raw as Record<string, unknown> : {};
  const retryHeader = Number(response.headers.get("Retry-After"));
  const retryAfterSeconds = typeof record.retryAfterSeconds === "number"
    ? record.retryAfterSeconds
    : Number.isFinite(retryHeader) && retryHeader > 0 ? retryHeader : undefined;
  const fallback = fallbackProblem(response.status, retryAfterSeconds);
  const problem: ProblemDetail = {
    ...fallback,
    type: typeof record.type === "string" ? record.type : undefined,
    title: typeof record.title === "string" ? record.title : fallback.title,
    status: typeof record.status === "number" ? record.status : response.status,
    detail: typeof record.detail === "string" && record.detail.trim() ? record.detail : fallback.detail,
    code: typeof record.code === "string" ? record.code : undefined,
    retryAfterSeconds,
  };
  throw new ApiError(problem);
}

async function readVoiceTurn(response: Response): Promise<VoiceTurnResult> {
  if (!response.ok) return throwVoiceError(response);
  const userText = decodeVoiceHeader(response.headers.get("X-User-Text"));
  const replyText = decodeVoiceHeader(response.headers.get("X-Reply-Text"));
  const sttProvider = decodeVoiceHeader(response.headers.get("X-Voice-STT-Provider")) || undefined;
  if (Platform.OS !== "web") {
    const bytes = new Uint8Array(await response.arrayBuffer());
    return { audioBytes: bytes, userText, replyText, sttProvider };
  }
  return {
    audioBlob: await response.blob(),
    userText,
    replyText,
    sttProvider,
  };
}

export async function getVoiceStatus(signal?: AbortSignal): Promise<VoiceStatusResponse> {
  const response = await fetch(`${baseUrl}/api/v1/voice/status`, { method: "GET", signal });
  if (!response.ok) return throwVoiceError(response);
  return response.json() as Promise<VoiceStatusResponse>;
}

export async function sendVoiceAudio({
  audioBlob,
  fileName = "voice.webm",
  history,
  editionCode,
  signal,
}: VoiceRequestOptions & { audioBlob: Blob; fileName?: string }): Promise<VoiceTurnResult> {
  const form = new FormData();
  form.append("audio", audioBlob, fileName);
  form.append("history", JSON.stringify(trimVoiceHistory(history)));
  if (editionCode) form.append("editionCode", editionCode);
  const response = await fetch(`${baseUrl}/api/v1/voice/stylist`, { method: "POST", body: form, signal });
  return readVoiceTurn(response);
}

export interface VoiceNativeFilePart {
  name: string;
  type: string;
  bytes: () => Promise<Uint8Array>;
}

export async function sendVoiceAudioFile({
  uri,
  fileName = "voice.m4a",
  mimeType = "audio/mp4",
  history,
  editionCode,
  signal,
}: VoiceRequestOptions & { uri: string; fileName?: string; mimeType?: string }): Promise<VoiceTurnResult> {
  const form = new FormData();
  const audioFile = new File(uri);
  const filePart: VoiceNativeFilePart = {
    name: fileName || audioFile.name || "voice.m4a",
    type: mimeType || audioFile.type || "audio/mp4",
    bytes: () => audioFile.bytes(),
  };
  form.append("audio", filePart as unknown as Blob);
  form.append("history", JSON.stringify(trimVoiceHistory(history)));
  if (editionCode) form.append("editionCode", editionCode);
  const response = await fetch(`${baseUrl}/api/v1/voice/stylist`, { method: "POST", body: form, signal });
  return readVoiceTurn(response);
}

export async function sendVoiceText({
  text,
  history,
  editionCode,
  signal,
}: VoiceRequestOptions & { text: string }): Promise<VoiceTurnResult> {
  const response = await fetch(`${baseUrl}/api/v1/voice/chat-tts`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Accept: "audio/mpeg, application/problem+json" },
    body: JSON.stringify({ text, history: trimVoiceHistory(history), ...(editionCode ? { editionCode } : {}) }),
    signal,
  });
  return readVoiceTurn(response);
}
