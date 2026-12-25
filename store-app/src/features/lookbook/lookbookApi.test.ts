import { apiClient } from "@/lib/apiClient";
import type { LookbookResponse, CreateLookbookRequest } from "./types";
import {
  buildLookbookShareUrl,
  createLookbook,
  deleteLookbook,
  fetchMyLookbooks,
  fetchSharedLookbook,
} from "./lookbookApi";

jest.mock("@/lib/apiClient", () => ({
  apiClient: {
    get: jest.fn(),
    post: jest.fn(),
    delete: jest.fn(),
  },
}));

const mockGet = apiClient.get as jest.Mock;
const mockPost = apiClient.post as jest.Mock;
const mockDelete = apiClient.delete as jest.Mock;

const lookbook: LookbookResponse = {
  id: 1,
  shareSlug: "summer-edit-abc123",
  title: "Summer Edit",
  description: null,
  editionCode: "1023",
  creatorName: "Asa",
  viewCount: 4,
  isPublic: true,
  items: [],
  totalPrice: 0,
  createdAt: "2026-12-25T00:00:00Z",
};

describe("lookbookApi", () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  it("fetches my lookbooks from the me endpoint", async () => {
    mockGet.mockResolvedValue([lookbook]);

    await expect(fetchMyLookbooks()).resolves.toEqual([lookbook]);
    expect(mockGet).toHaveBeenCalledTimes(1);
    expect(mockGet).toHaveBeenCalledWith("/api/v1/lookbooks/me");
  });

  it("fetches a shared lookbook with an encoded slug and skipAuth", async () => {
    mockGet.mockResolvedValue(lookbook);

    await expect(fetchSharedLookbook("summer edit/2026&x")).resolves.toEqual(lookbook);
    expect(mockGet).toHaveBeenCalledWith(
      `/api/v1/lookbooks/${encodeURIComponent("summer edit/2026&x")}`,
      { skipAuth: true },
    );
  });

  it("creates a lookbook with the POST body", async () => {
    const body: CreateLookbookRequest = {
      title: "Autumn Layering",
      description: "Office looks",
      editionCode: "1201",
      productIds: [10, 20],
      notes: { "10": "Layer with coat" },
    };
    mockPost.mockResolvedValue(lookbook);

    await expect(createLookbook(body)).resolves.toEqual(lookbook);
    expect(mockPost).toHaveBeenCalledTimes(1);
    expect(mockPost).toHaveBeenCalledWith("/api/v1/lookbooks", body);
  });

  it("deletes a lookbook by id", async () => {
    mockDelete.mockResolvedValue(undefined);

    await expect(deleteLookbook(42)).resolves.toBeUndefined();
    expect(mockDelete).toHaveBeenCalledTimes(1);
    expect(mockDelete).toHaveBeenCalledWith("/api/v1/lookbooks/42");
  });

  it("builds the default share URL on snidel-store-web with encoded slug", () => {
    const previousLandingUrl = process.env.EXPO_PUBLIC_LANDING_URL;
    delete process.env.EXPO_PUBLIC_LANDING_URL;
    try {
      const url = buildLookbookShareUrl("summer-edit-abc123");
      expect(url).toBe(
        "https://snidel-store-web.vercel.app/my-select/summer-edit-abc123",
      );
      expect(url).not.toContain("snidel-asa-ruka.vercel.app");
      expect(buildLookbookShareUrl("summer edit/2026&x")).toBe(
        "https://snidel-store-web.vercel.app/my-select/summer%20edit%2F2026%26x",
      );
    } finally {
      if (previousLandingUrl === undefined) {
        delete process.env.EXPO_PUBLIC_LANDING_URL;
      } else {
        process.env.EXPO_PUBLIC_LANDING_URL = previousLandingUrl;
      }
    }
  });

  it("propagates errors from the api client", async () => {
    const error = { status: 403, code: "FORBIDDEN", title: "Forbidden" };
    mockGet.mockRejectedValue(error);
    mockPost.mockRejectedValue(error);
    mockDelete.mockRejectedValue(error);

    await expect(fetchMyLookbooks()).rejects.toBe(error);
    await expect(fetchSharedLookbook("slug")).rejects.toBe(error);
    await expect(createLookbook({ title: "X", productIds: [] })).rejects.toBe(error);
    await expect(deleteLookbook(1)).rejects.toBe(error);
  });
});
