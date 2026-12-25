import { File } from "expo-file-system";
import { ApiError, type ProblemDetail } from "@/types/problemDetail";

const baseUrl = (
  process.env.EXPO_PUBLIC_API_BASE_URL ??
  process.env.EXPO_PUBLIC_API_URL ??
  "https://snidel-store-api.onrender.com"
).replace(/\/+$/, "");

const DEFAULT_STORE_WEB_URL = "https://snidel-store-web.vercel.app";

export const MAX_TRYON_IMAGE_BYTES = 5 * 1024 * 1024;
export const ALLOWED_TRYON_IMAGE_TYPES = ["image/jpeg", "image/png", "image/webp"] as const;

export type TryOnEditionCode = "1023" | "1201";

export interface TryOnImageUpload {
  uri: string;
  fileName?: string | null;
  mimeType?: string | null;
  size?: number;
  /** Web-only File returned by expo-image-picker; native uploads stream from uri. */
  file?: Blob | null;
}

export interface TryOnResult {
  status: "GENERATED" | "FALLBACK_EDITORIAL";
  resultImageDataUrl?: string;
  stylingCaption?: string;
  productName?: string;
  editionCode?: string;
}

export function normalizeTryOnImageType(mimeType?: string | null): string {
  const normalized = (mimeType ?? "").trim().toLowerCase();
  return normalized === "image/jpg" ? "image/jpeg" : normalized;
}

export function inferTryOnImageType(asset: {
  mimeType?: string | null;
  fileName?: string | null;
  uri: string;
}): string {
  const declared = normalizeTryOnImageType(asset.mimeType);
  if (declared) return declared;
  const name = (asset.fileName ?? asset.uri).toLowerCase();
  if (name.endsWith(".png")) return "image/png";
  if (name.endsWith(".webp")) return "image/webp";
  return "image/jpeg";
}

export function validateTryOnImage(image: TryOnImageUpload): string | undefined {
  const type = normalizeTryOnImageType(image.mimeType);
  if (!(ALLOWED_TRYON_IMAGE_TYPES as readonly string[]).includes(type)) {
    return "Chỉ hỗ trợ ảnh JPG, PNG hoặc WEBP. Vui lòng chọn ảnh khác.";
  }
  if (image.size !== undefined && image.size > MAX_TRYON_IMAGE_BYTES) {
    return "Ảnh vượt quá dung lượng 5 MB. Vui lòng chọn ảnh nhỏ hơn.";
  }
  if (image.size === 0) {
    return "Ảnh không hợp lệ hoặc rỗng. Vui lòng chọn ảnh khác.";
  }
  return undefined;
}

export function buildPassportUrl(slug: string): string {
  const base = (
    process.env.EXPO_PUBLIC_STORE_WEB_URL ?? DEFAULT_STORE_WEB_URL
  ).replace(/\/+$/, "");
  return `${base}/passport/${encodeURIComponent(slug)}`;
}

interface NativeFilePart {
  name: string;
  type: string;
  bytes: () => Promise<Uint8Array>;
}

function throwTryOnError(response: Response, raw: unknown): never {
  const record = typeof raw === "object" && raw !== null ? (raw as Record<string, unknown>) : {};
  const status = typeof record.status === "number" ? record.status : response.status;
  const retryHeader = Number(response.headers.get("Retry-After"));
  const retryAfterSeconds =
    typeof record.retryAfterSeconds === "number"
      ? record.retryAfterSeconds
      : Number.isFinite(retryHeader) && retryHeader > 0
        ? retryHeader
        : undefined;
  const fallbackDetail =
    status === 503
      ? "Dịch vụ thử đồ AI hiện chưa được cấu hình."
      : status === 429
        ? `Bạn đã gửi hơi nhiều yêu cầu. Vui lòng thử lại sau${retryAfterSeconds ? ` ${retryAfterSeconds} giây` : ""}.`
        : "Không thể tạo ảnh thử đồ. Vui lòng thử lại.";
  const problem: ProblemDetail = {
    status,
    title:
      typeof record.title === "string" && record.title.trim()
        ? record.title
        : status === 503
          ? "Dịch vụ chưa sẵn sàng"
          : "Yêu cầu không thành công",
    detail:
      typeof record.detail === "string" && record.detail.trim()
        ? record.detail
        : fallbackDetail,
    code: typeof record.code === "string" ? record.code : undefined,
    retryAfterSeconds,
  };
  throw new ApiError(problem);
}

export async function submitTryOn({
  image,
  productSlug,
  editionCode,
  signal,
}: {
  image: TryOnImageUpload;
  productSlug: string;
  editionCode?: TryOnEditionCode;
  signal?: AbortSignal;
}): Promise<TryOnResult> {
  const validationError = validateTryOnImage(image);
  if (validationError) throw new Error(validationError);
  const mimeType = normalizeTryOnImageType(image.mimeType);
  const fileName =
    image.fileName?.trim() ||
    (mimeType === "image/png"
      ? "tryon-person.png"
      : mimeType === "image/webp"
        ? "tryon-person.webp"
        : "tryon-person.jpg");

  const form = new FormData();
  if (image.file) {
    form.append("personImage", image.file, fileName);
  } else {
    const imageFile = new File(image.uri);
    const filePart: NativeFilePart = {
      name: fileName,
      type: mimeType,
      bytes: () => imageFile.bytes(),
    };
    form.append("personImage", filePart as unknown as Blob);
  }
  form.append("productSlug", productSlug);
  if (editionCode) form.append("editionCode", editionCode);

  let response: Response;
  try {
    response = await fetch(`${baseUrl}/api/v1/try-on`, {
      method: "POST",
      headers: { Accept: "application/json, application/problem+json" },
      body: form,
      signal,
    });
  } catch (caught) {
    if ((caught as { name?: string } | null)?.name === "AbortError") throw caught;
    throw new ApiError({
      status: 0,
      title: "Lỗi kết nối",
      detail: "Không thể kết nối đến máy chủ. Vui lòng kiểm tra mạng và thử lại.",
      code: "NETWORK_ERROR",
    });
  }

  if (!response.ok) {
    let raw: unknown;
    try {
      raw = await response.json();
    } catch {
      raw = null;
    }
    return throwTryOnError(response, raw);
  }

  const payload = (await response.json()) as Record<string, unknown>;
  return {
    status: payload.status === "GENERATED" ? "GENERATED" : "FALLBACK_EDITORIAL",
    resultImageDataUrl:
      typeof payload.resultImageDataUrl === "string" ? payload.resultImageDataUrl : undefined,
    stylingCaption:
      typeof payload.stylingCaption === "string" ? payload.stylingCaption : undefined,
    productName: typeof payload.productName === "string" ? payload.productName : undefined,
    editionCode: typeof payload.editionCode === "string" ? payload.editionCode : undefined,
  };
}
