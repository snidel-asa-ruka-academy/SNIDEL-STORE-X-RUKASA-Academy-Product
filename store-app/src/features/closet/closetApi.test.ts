import { apiClient } from "@/lib/apiClient";
import type { ClosetItem, ClosetOverview, CreateClosetItemRequest } from "./types";
import {
  addClosetItem,
  deleteClosetItem,
  fetchClosetOverview,
} from "./closetApi";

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

const closetItem: ClosetItem = {
  id: 5,
  name: "Beige trench coat",
  category: "outerwear",
  colorName: "Beige",
  notes: null,
  imageUrl: null,
  createdAt: "2026-12-25T00:00:00Z",
};

const overview: ClosetOverview = {
  purchasedItems: [
    {
      productId: 7,
      productName: "Ribbon Tweed Mini Dress",
      productSlug: "ribbon-tweed-mini-dress",
      color: "Blush",
      size: "S",
      imageUrl: null,
      orderCode: "SO-2026-000123",
      purchasedAt: "2026-12-01T00:00:00Z",
    },
  ],
  customItems: [closetItem],
};

describe("closetApi", () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  it("fetches the closet overview", async () => {
    mockGet.mockResolvedValue(overview);

    await expect(fetchClosetOverview()).resolves.toEqual(overview);
    expect(mockGet).toHaveBeenCalledTimes(1);
    expect(mockGet).toHaveBeenCalledWith("/api/v1/closet");
  });

  it("adds a closet item with the POST body", async () => {
    const body: CreateClosetItemRequest = {
      name: "Ivory blouse",
      category: "top",
      colorName: "Ivory",
      notes: "Dry clean only",
      imageUrl: "https://cdn.test/blouse.webp",
    };
    mockPost.mockResolvedValue(closetItem);

    await expect(addClosetItem(body)).resolves.toEqual(closetItem);
    expect(mockPost).toHaveBeenCalledTimes(1);
    expect(mockPost).toHaveBeenCalledWith("/api/v1/closet", body);
  });

  it("deletes a closet item by id", async () => {
    mockDelete.mockResolvedValue(undefined);

    await expect(deleteClosetItem(5)).resolves.toBeUndefined();
    expect(mockDelete).toHaveBeenCalledTimes(1);
    expect(mockDelete).toHaveBeenCalledWith("/api/v1/closet/5");
  });

  it("propagates errors from the api client", async () => {
    const error = { status: 404, code: "NOT_FOUND", title: "Not found" };
    mockGet.mockRejectedValueOnce(error);
    mockPost.mockRejectedValueOnce(error);
    mockDelete.mockRejectedValueOnce(error);

    await expect(fetchClosetOverview()).rejects.toBe(error);
    await expect(
      addClosetItem({ name: "X", category: "top" }),
    ).rejects.toBe(error);
    await expect(deleteClosetItem(5)).rejects.toBe(error);
  });
});
