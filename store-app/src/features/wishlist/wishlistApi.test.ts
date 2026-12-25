import { apiClient } from "@/lib/apiClient";
import type { WishlistItem } from "./types";
import { addToWishlist, fetchWishlist, removeFromWishlist } from "./wishlistApi";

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

const item: WishlistItem = {
  id: 11,
  productId: 42,
  slug: "ribbon-tweed-mini-dress",
  name: "Ribbon Tweed Mini Dress",
  basePrice: 3590000,
  primaryImageUrl: "https://cdn.test/dress.webp",
  editionCode: "1201",
  createdAt: "2026-12-25T00:00:00Z",
};

describe("wishlistApi", () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  it("fetches the wishlist", async () => {
    mockGet.mockResolvedValue([item]);

    await expect(fetchWishlist()).resolves.toEqual([item]);
    expect(mockGet).toHaveBeenCalledTimes(1);
    expect(mockGet).toHaveBeenCalledWith("/api/v1/wishlist");
  });

  it("adds a product by id", async () => {
    mockPost.mockResolvedValue(item);

    await expect(addToWishlist(42)).resolves.toEqual(item);
    expect(mockPost).toHaveBeenCalledTimes(1);
    expect(mockPost).toHaveBeenCalledWith("/api/v1/wishlist/42");
  });

  it("removes a product by id", async () => {
    mockDelete.mockResolvedValue(undefined);

    await expect(removeFromWishlist(42)).resolves.toBeUndefined();
    expect(mockDelete).toHaveBeenCalledTimes(1);
    expect(mockDelete).toHaveBeenCalledWith("/api/v1/wishlist/42");
  });

  it("propagates errors from the api client", async () => {
    const error = { status: 404, code: "NOT_FOUND", title: "Not found" };
    mockGet.mockRejectedValueOnce(error);
    mockPost.mockRejectedValueOnce(error);
    mockDelete.mockRejectedValueOnce(error);

    await expect(fetchWishlist()).rejects.toBe(error);
    await expect(addToWishlist(42)).rejects.toBe(error);
    await expect(removeFromWishlist(42)).rejects.toBe(error);
  });
});
