import { ApiError, type ProblemDetail } from "@/types/problemDetail";
import { getFirebaseIdToken } from "./firebase";
import { secureStorage } from "./secureStorage";

export interface ApiClientConfig {
  baseUrl?: string;
  getToken?: (forceRefresh?: boolean) => Promise<string | null>;
  onUnauthorized?: () => void | Promise<void>;
  onAccountLocked?: () => void | Promise<void>;
  fetchFn?: typeof fetch;
}

export interface RequestOptions extends Omit<RequestInit, "body"> {
  body?: unknown;
  skipAuth?: boolean;
  idempotencyKey?: string;
}

function defaultDetailForStatus(status: number, retryAfterSeconds?: number): string {
  switch (status) {
    case 401:
      return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.";
    case 403:
      return "Bạn không có quyền thực hiện thao tác này.";
    case 404:
      return "Không tìm thấy dữ liệu yêu cầu.";
    case 409:
      return "Dữ liệu đã thay đổi hoặc không đủ tồn kho. Vui lòng kiểm tra lại.";
    case 423:
      return retryAfterSeconds !== undefined
        ? `Tài khoản tạm thời bị khóa. Vui lòng thử lại sau ${retryAfterSeconds} giây.`
        : "Tài khoản đã bị khóa. Vui lòng liên hệ hỗ trợ.";
    default:
      return status >= 500
        ? "Hệ thống đang gặp sự cố. Vui lòng thử lại sau."
        : "Yêu cầu không hợp lệ. Vui lòng kiểm tra lại thông tin.";
  }
}

function isProblemRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function parseProblemDetail(raw: unknown, status: number): ProblemDetail {
  if (!isProblemRecord(raw)) {
    return {
      status,
      title: "Lỗi yêu cầu",
      detail: defaultDetailForStatus(status),
    };
  }

  const parsedStatus = typeof raw.status === "number" ? raw.status : status;
  const retryAfter =
    typeof raw.retryAfterSeconds === "number" ? raw.retryAfterSeconds : undefined;
  const detail =
    typeof raw.detail === "string" && raw.detail.trim().length > 0
      ? raw.detail
      : defaultDetailForStatus(parsedStatus, retryAfter);

  const fieldErrors = isProblemRecord(raw.errors)
    ? Object.fromEntries(
        Object.entries(raw.errors).filter(
          (entry): entry is [string, string] => typeof entry[1] === "string",
        ),
      )
    : undefined;

  return {
    type: typeof raw.type === "string" ? raw.type : undefined,
    title: typeof raw.title === "string" && raw.title.trim().length > 0 ? raw.title : "Lỗi yêu cầu",
    status: parsedStatus,
    detail,
    instance: typeof raw.instance === "string" ? raw.instance : undefined,
    code: typeof raw.code === "string" ? raw.code : undefined,
    field: typeof raw.field === "string" ? raw.field : undefined,
    errors: fieldErrors,
    retryAfterSeconds: retryAfter,
  };
}

export interface ApiClientHandlers {
  onUnauthorized?: () => void | Promise<void>;
  onAccountLocked?: () => void | Promise<void>;
}

const runtimeHandlers: ApiClientHandlers = {};

export function setApiClientHandlers(handlers: ApiClientHandlers): () => void {
  runtimeHandlers.onUnauthorized = handlers.onUnauthorized;
  runtimeHandlers.onAccountLocked = handlers.onAccountLocked;
  return () => {
    if (runtimeHandlers.onUnauthorized === handlers.onUnauthorized) {
      runtimeHandlers.onUnauthorized = undefined;
    }
    if (runtimeHandlers.onAccountLocked === handlers.onAccountLocked) {
      runtimeHandlers.onAccountLocked = undefined;
    }
  };
}

export function createApiClient(config: ApiClientConfig = {}, useRuntimeHandlers = false) {
  const rawBaseUrl =
    config.baseUrl ??
    process.env.EXPO_PUBLIC_API_BASE_URL ??
    process.env.EXPO_PUBLIC_API_URL ??
    "https://store-api-production-4dc20049.up.railway.app";
  const baseUrl = rawBaseUrl.replace(/\/+$/, "");
  const getToken =
    config.getToken ??
    (async (forceRefresh = false) =>
      (await getFirebaseIdToken(forceRefresh)) ?? (await secureStorage.getAccessToken()));
  const fetchFn = config.fetchFn ?? fetch;

  async function request<T>(
    path: string,
    options: RequestOptions = {},
    hasRetried = false,
    overrideToken?: string,
  ): Promise<T> {
    const normalizedPath = path.startsWith("/") ? path : `/${path}`;
    const url = `${baseUrl}${normalizedPath}`;

    const headers = new Headers(options.headers);
    if (!headers.has("Accept")) {
      headers.set("Accept", "application/json, application/problem+json");
    }
    if (options.idempotencyKey && !headers.has("Idempotency-Key")) {
      headers.set("Idempotency-Key", options.idempotencyKey);
    }

    let serializedBody: BodyInit | undefined;
    if (options.body !== undefined) {
      if (typeof FormData !== "undefined" && options.body instanceof FormData) {
        serializedBody = options.body;
      } else {
        if (!headers.has("Content-Type")) {
          headers.set("Content-Type", "application/json");
        }
        serializedBody = JSON.stringify(options.body);
      }
    }

    if (!options.skipAuth) {
      const token = overrideToken ?? (await getToken(hasRetried));
      if (token) {
        headers.set("Authorization", `Bearer ${token}`);
      }
    }

    let response: Response;
    try {
      response = await fetchFn(url, {
        ...options,
        headers,
        body: serializedBody,
      });
    } catch {
      throw new ApiError({
        status: 0,
        title: "Lỗi kết nối",
        detail: "Không thể kết nối đến máy chủ. Vui lòng kiểm tra mạng và thử lại.",
        code: "NETWORK_ERROR",
      });
    }

    if (response.status === 204) {
      return undefined as T;
    }

    const contentType = response.headers.get("content-type") ?? "";
    const isJson =
      contentType.includes("application/json") ||
      contentType.includes("application/problem+json");

    let payload: unknown = null;
    if (isJson) {
      try {
        payload = await response.json();
      } catch {
        payload = null;
      }
    }

    if (!response.ok) {
      if (response.status === 401 && !options.skipAuth && !hasRetried) {
        const refreshedToken = await getToken(true);
        if (refreshedToken) {
          return request<T>(path, options, true, refreshedToken);
        }
      }

      const problem = parseProblemDetail(payload, response.status);
      const unauthorizedHandler =
        config.onUnauthorized ?? (useRuntimeHandlers ? runtimeHandlers.onUnauthorized : undefined);
      const lockedHandler =
        config.onAccountLocked ?? (useRuntimeHandlers ? runtimeHandlers.onAccountLocked : undefined);
      if (response.status === 401 && unauthorizedHandler) {
        await unauthorizedHandler();
      }
      if (response.status === 423 && lockedHandler) {
        await lockedHandler();
      }
      throw new ApiError(problem);
    }

    return payload as T;
  }

  return {
    get: <T>(path: string, options?: Omit<RequestOptions, "method" | "body">) =>
      request<T>(path, { ...options, method: "GET" }),
    post: <T>(path: string, body?: unknown, options?: Omit<RequestOptions, "method" | "body">) =>
      request<T>(path, { ...options, method: "POST", body }),
    put: <T>(path: string, body?: unknown, options?: Omit<RequestOptions, "method" | "body">) =>
      request<T>(path, { ...options, method: "PUT", body }),
    patch: <T>(path: string, body?: unknown, options?: Omit<RequestOptions, "method" | "body">) =>
      request<T>(path, { ...options, method: "PATCH", body }),
    delete: <T>(path: string, options?: Omit<RequestOptions, "method" | "body">) =>
      request<T>(path, { ...options, method: "DELETE" }),
  };
}

export const apiClient = createApiClient({}, true);
