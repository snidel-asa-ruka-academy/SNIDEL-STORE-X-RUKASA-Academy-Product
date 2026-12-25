import { ApiError, type ProblemDetail } from "@/types/problemDetail";
import { Platform } from "react-native";
import { File } from "expo-file-system";
import type {
  VoiceAction,
  VoiceComparisonCard,
  VoiceComparisonItem,
  VoiceFilterCatalogAction,
  VoiceHistoryMessage,
  VoiceOutfitCard,
  VoiceOutfitItem,
  VoiceOutfitItemVariant,
  VoiceProductCard,
  VoiceStatusResponse,
  VoiceTurnResult,
} from "./types";

const baseUrl = (
  process.env.EXPO_PUBLIC_API_BASE_URL ??
  process.env.EXPO_PUBLIC_API_URL ??
  "https://snidel-store-api.onrender.com"
).replace(/\/+$/, "");

export const MAX_VOICE_IMAGE_BYTES = 5 * 1024 * 1024;
export const ALLOWED_VOICE_IMAGE_TYPES = ["image/jpeg", "image/png", "image/webp"] as const;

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

function parseJsonHeader(raw: string | null): unknown {
  if (!raw) return undefined;
  try { return JSON.parse(decodeVoiceHeader(raw)); } catch { return undefined; }
}

function optionalTrimmedString(value: unknown): string | undefined {
  return typeof value === "string" && value.trim() ? value.trim() : undefined;
}

function finiteNumber(value: unknown): number | undefined {
  return typeof value === "number" && Number.isFinite(value) ? value : undefined;
}

function parseProductsValue(parsed: unknown): VoiceProductCard[] | undefined {
  if (!Array.isArray(parsed)) return undefined;
  const valid = parsed.filter((p): p is VoiceProductCard => typeof p === "object" && p !== null && Number.isFinite(p.id) && typeof p.name === "string" && !!p.name && typeof p.slug === "string" && !!p.slug && Number.isFinite(p.basePrice) && typeof p.inStock === "boolean");
  return valid.length ? valid : undefined;
}

export function parseVoiceProducts(raw: string | null): VoiceProductCard[] | undefined {
  return parseProductsValue(parseJsonHeader(raw));
}

export function parseVoiceAction(raw: string | null): VoiceAction | undefined {
  const parsed = parseJsonHeader(raw);
  if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) return undefined;
  const a = parsed as Record<string, unknown>;
  const actionType = optionalTrimmedString(a.type)?.toUpperCase();
  if (actionType === "FILTER_CATALOG") {
    const action: VoiceFilterCatalogAction = { type: "FILTER_CATALOG" };
    const editionCode = optionalTrimmedString(a.editionCode);
    const categorySlug = optionalTrimmedString(a.categorySlug);
    const maxPrice = finiteNumber(a.maxPrice);
    const size = optionalTrimmedString(a.size);
    const sort = optionalTrimmedString(a.sort);
    const searchQuery = optionalTrimmedString(a.searchQuery);
    if (editionCode) action.editionCode = editionCode;
    if (categorySlug) action.categorySlug = categorySlug;
    if (maxPrice !== undefined && maxPrice >= 0) action.maxPrice = maxPrice;
    if (size) action.size = size;
    if (sort) action.sort = sort;
    if (searchQuery) action.searchQuery = searchQuery;
    return action;
  }
  if (typeof a.slug !== "string" || !a.slug || typeof a.productName !== "string" || !a.productName) return undefined;
  if (actionType === "OPEN_PRODUCT") return { type: "OPEN_PRODUCT", slug: a.slug, productName: a.productName };
  if (actionType !== "ADD_TO_CART" || !Number.isFinite(a.productId) || !Number.isFinite(a.variantId) || typeof a.sku !== "string" || typeof a.colorName !== "string" || typeof a.size !== "string" || !Number.isFinite(a.unitPrice) || !Number.isFinite(a.quantity) || !Number.isFinite(a.availableStock)) return undefined;
  return a as unknown as VoiceAction;
}

function parseOutfitVariant(raw: unknown): VoiceOutfitItemVariant | undefined {
  if (typeof raw !== "object" || raw === null || Array.isArray(raw)) return undefined;
  const v = raw as Record<string, unknown>;
  const variantId = finiteNumber(v.variantId);
  const sku = optionalTrimmedString(v.sku);
  const colorName = optionalTrimmedString(v.colorName);
  const size = optionalTrimmedString(v.size);
  const price = finiteNumber(v.price);
  const stock = finiteNumber(v.stock);
  if (variantId === undefined || variantId <= 0 || !sku || !colorName || !size || price === undefined || price < 0 || stock === undefined || stock < 0) return undefined;
  const variant: VoiceOutfitItemVariant = { variantId, sku, colorName, size, price, stock };
  const colorHex = optionalTrimmedString(v.colorHex);
  if (colorHex) variant.colorHex = colorHex;
  return variant;
}

function parseOutfitItem(raw: unknown): VoiceOutfitItem | undefined {
  if (typeof raw !== "object" || raw === null || Array.isArray(raw)) return undefined;
  const v = raw as Record<string, unknown>;
  const productId = finiteNumber(v.productId);
  const slug = optionalTrimmedString(v.slug);
  const productName = optionalTrimmedString(v.productName);
  const basePrice = finiteNumber(v.basePrice);
  if (productId === undefined || productId <= 0 || !slug || !productName || basePrice === undefined || basePrice < 0 || !Array.isArray(v.variants)) return undefined;
  const variants = v.variants.map(parseOutfitVariant).filter((variant): variant is VoiceOutfitItemVariant => Boolean(variant));
  if (variants.length === 0) return undefined;
  const requestedSelected = finiteNumber(v.selectedVariantId);
  const selected = variants.find((variant) => variant.variantId === requestedSelected) ?? variants.find((variant) => variant.stock > 0) ?? variants[0];
  const item: VoiceOutfitItem = { productId, slug, productName, basePrice, selectedVariantId: selected.variantId, variants };
  const imageUrl = optionalTrimmedString(v.imageUrl);
  if (imageUrl) item.imageUrl = imageUrl;
  return item;
}

function parseOutfitValue(parsed: unknown): VoiceOutfitCard | undefined {
  const root = Array.isArray(parsed) ? parsed[0] : parsed;
  if (typeof root !== "object" || root === null || Array.isArray(root)) return undefined;
  const r = root as Record<string, unknown>;
  const title = optionalTrimmedString(r.title);
  if (!title || !Array.isArray(r.items)) return undefined;
  const reason = optionalTrimmedString(r.reason) ?? "";
  const items = r.items.map(parseOutfitItem).filter((item): item is VoiceOutfitItem => Boolean(item));
  if (items.length === 0) return undefined;
  return { title, reason, items };
}

export function parseVoiceOutfit(raw: string | null): VoiceOutfitCard | undefined {
  return parseOutfitValue(parseJsonHeader(raw));
}

function parseComparisonItem(raw: unknown): VoiceComparisonItem | undefined {
  if (typeof raw !== "object" || raw === null || Array.isArray(raw)) return undefined;
  const v = raw as Record<string, unknown>;
  const slug = optionalTrimmedString(v.slug);
  const name = optionalTrimmedString(v.name) ?? optionalTrimmedString(v.productName);
  const basePrice = finiteNumber(v.basePrice) ?? finiteNumber(v.price);
  if (!slug || !name || basePrice === undefined || basePrice < 0 || typeof v.inStock !== "boolean") return undefined;
  const item: VoiceComparisonItem = { slug, name, basePrice, inStock: v.inStock };
  const editionCode = optionalTrimmedString(v.editionCode);
  const primaryImageUrl = optionalTrimmedString(v.primaryImageUrl) ?? optionalTrimmedString(v.imageUrl);
  const highlight = optionalTrimmedString(v.highlight);
  if (editionCode) item.editionCode = editionCode;
  if (primaryImageUrl) item.primaryImageUrl = primaryImageUrl;
  if (highlight) item.highlight = highlight;
  return item;
}

function parseComparisonValue(parsed: unknown): VoiceComparisonCard | undefined {
  const root = Array.isArray(parsed) ? parsed[0] : parsed;
  if (typeof root !== "object" || root === null || Array.isArray(root)) return undefined;
  const r = root as Record<string, unknown>;
  const title = optionalTrimmedString(r.title);
  if (!title || !Array.isArray(r.items)) return undefined;
  const items = r.items.map(parseComparisonItem).filter((item): item is VoiceComparisonItem => Boolean(item));
  if (items.length === 0) return undefined;
  return { title, items };
}

export function parseVoiceComparison(raw: string | null): VoiceComparisonCard | undefined {
  return parseComparisonValue(parseJsonHeader(raw));
}

async function readVoiceTurn(response: Response): Promise<VoiceTurnResult> {
  if (!response.ok) return throwVoiceError(response);
  const userText = decodeVoiceHeader(response.headers.get("X-User-Text"));
  const replyText = decodeVoiceHeader(response.headers.get("X-Reply-Text"));
  const sttProvider = decodeVoiceHeader(response.headers.get("X-Voice-STT-Provider")) || undefined;
  const products = parseVoiceProducts(response.headers.get("X-Voice-Products"));
  const action = parseVoiceAction(response.headers.get("X-Voice-Action"));
  const outfit = parseVoiceOutfit(response.headers.get("X-Voice-Outfit"));
  const comparison = parseVoiceComparison(response.headers.get("X-Voice-Comparison"));
  if (Platform.OS !== "web") {
    const bytes = new Uint8Array(await response.arrayBuffer());
    return { audioBytes: bytes, userText, replyText, sttProvider, products, action, outfit, comparison };
  }
  return {
    audioBlob: await response.blob(),
    userText,
    replyText,
    sttProvider,
    products,
    action,
    outfit,
    comparison,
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

export interface VoiceImageUpload {
  uri: string;
  fileName?: string | null;
  mimeType?: string | null;
  size?: number;
  /** Web-only File returned by expo-image-picker; native uploads stream from uri. */
  file?: Blob | null;
}

function normalizeVoiceImageType(mimeType?: string | null): string {
  const normalized = (mimeType ?? "").trim().toLowerCase();
  return normalized === "image/jpg" ? "image/jpeg" : normalized;
}

export function validateVoiceImage(image: VoiceImageUpload): string | undefined {
  const type = normalizeVoiceImageType(image.mimeType);
  if (!(ALLOWED_VOICE_IMAGE_TYPES as readonly string[]).includes(type)) {
    return "Chỉ hỗ trợ ảnh JPG, PNG hoặc WEBP. Vui lòng chọn ảnh khác.";
  }
  if (image.size !== undefined && image.size > MAX_VOICE_IMAGE_BYTES) {
    return "Ảnh vượt quá dung lượng 5 MB. Vui lòng chọn ảnh nhỏ hơn.";
  }
  if (image.size === 0) {
    return "Ảnh không hợp lệ hoặc rỗng. Vui lòng chọn ảnh khác.";
  }
  return undefined;
}

export async function sendVoiceImageStylist({
  image,
  question,
  editionCode,
  signal,
}: {
  image: VoiceImageUpload;
  question?: string;
  editionCode?: string;
  signal?: AbortSignal;
}): Promise<VoiceTurnResult> {
  const validationError = validateVoiceImage(image);
  if (validationError) throw new Error(validationError);
  const mimeType = normalizeVoiceImageType(image.mimeType);
  const fileName = image.fileName?.trim() || (mimeType === "image/png" ? "stylist-image.png" : mimeType === "image/webp" ? "stylist-image.webp" : "stylist-image.jpg");
  const form = new FormData();
  if (image.file) {
    form.append("image", image.file, fileName);
  } else {
    const imageFile = new File(image.uri);
    const filePart: VoiceNativeFilePart = {
      name: fileName,
      type: mimeType,
      bytes: () => imageFile.bytes(),
    };
    form.append("image", filePart as unknown as Blob);
  }
  const cleanQuestion = question?.trim();
  if (cleanQuestion) form.append("question", cleanQuestion);
  if (editionCode) form.append("editionCode", editionCode);
  const response = await fetch(`${baseUrl}/api/v1/voice/image-stylist`, {
    method: "POST",
    headers: { Accept: "application/json, application/problem+json" },
    body: form,
    signal,
  });
  if (!response.ok) return throwVoiceError(response);
  const contentType = response.headers.get("content-type") ?? "";
  if (contentType.includes("application/json")) {
    // Backend /image-stylist returns JSON (no TTS audio) instead of X-Voice-* headers.
    const payload = await response.json() as Record<string, unknown>;
    return {
      userText: cleanQuestion ?? "",
      replyText: typeof payload.replyText === "string" ? payload.replyText : "",
      products: parseProductsValue(payload.products),
      outfit: parseOutfitValue(payload.outfit),
      comparison: parseComparisonValue(payload.comparison),
    };
  }
  return readVoiceTurn(response);
}
