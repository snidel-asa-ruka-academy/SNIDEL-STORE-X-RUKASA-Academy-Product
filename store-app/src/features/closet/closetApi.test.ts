import { apiClient } from "@/lib/apiClient";
import type {
  ClosetItem,
  ClosetOverview,
  ClosetWearStat,
  CreateCalendarEntryRequest,
  CreateClosetItemRequest,
  OutfitCalendarEntry,
} from "./types";
import {
  addClosetItem,
  createCalendarEntry,
  deleteCalendarEntry,
  deleteClosetItem,
  fetchClosetCalendar,
  fetchClosetOverview,
  fetchWearStats,
  recordClosetWear,
  toggleCalendarWorn,
} from "./closetApi";

jest.mock("@/lib/apiClient", () => ({
  apiClient: {
    get: jest.fn(),
    post: jest.fn(),
    patch: jest.fn(),
    delete: jest.fn(),
  },
}));

const mockGet = apiClient.get as jest.Mock;
const mockPost = apiClient.post as jest.Mock;
const mockPatch = apiClient.patch as jest.Mock;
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

const wearStat: ClosetWearStat = {
  itemSource: "CUSTOM",
  itemRefId: 5,
  wearCount: 4,
  lastWornAt: "2026-12-25T00:00:00Z",
  costPerWear: 125000,
};

const calendarEntry: OutfitCalendarEntry = {
  id: 11,
  plannedDate: "2026-12-25",
  title: "Hẹn cà phê cuối tuần",
  occasion: "casual",
  weatherSummary: "Mát mẻ 22°C",
  itemsJson: "[]",
  worn: false,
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

  it("fetches wear stats", async () => {
    mockGet.mockResolvedValue([wearStat]);

    await expect(fetchWearStats()).resolves.toEqual([wearStat]);
    expect(mockGet).toHaveBeenCalledTimes(1);
    expect(mockGet).toHaveBeenCalledWith("/api/v1/closet/wear-stats");
  });

  it("records a wear event with itemSource and itemRefId", async () => {
    mockPost.mockResolvedValue(wearStat);

    await expect(recordClosetWear("CUSTOM", 5)).resolves.toEqual(wearStat);
    expect(mockPost).toHaveBeenCalledTimes(1);
    expect(mockPost).toHaveBeenCalledWith("/api/v1/closet/wear", {
      itemSource: "CUSTOM",
      itemRefId: 5,
    });
  });

  it("fetches calendar entries for a date range", async () => {
    mockGet.mockResolvedValue([calendarEntry]);

    await expect(
      fetchClosetCalendar("2026-12-22", "2026-12-28"),
    ).resolves.toEqual([calendarEntry]);
    expect(mockGet).toHaveBeenCalledTimes(1);
    expect(mockGet).toHaveBeenCalledWith(
      "/api/v1/closet/calendar?from=2026-12-22&to=2026-12-28",
    );
  });

  it("creates a calendar entry with the POST body", async () => {
    const payload: CreateCalendarEntryRequest = {
      plannedDate: "2026-12-25",
      title: "Hẹn cà phê cuối tuần",
      occasion: "casual",
      weatherSummary: "Mát mẻ 22°C",
      itemsJson: "[]",
    };
    const created = { created: true, plannedDate: "2026-12-25" };
    mockPost.mockResolvedValue(created);

    await expect(createCalendarEntry(payload)).resolves.toEqual(created);
    expect(mockPost).toHaveBeenCalledTimes(1);
    expect(mockPost).toHaveBeenCalledWith("/api/v1/closet/calendar", payload);
  });

  it("toggles calendar worn state with PATCH", async () => {
    const updated = { id: 11, worn: true };
    mockPatch.mockResolvedValue(updated);

    await expect(toggleCalendarWorn(11, true)).resolves.toEqual(updated);
    expect(mockPatch).toHaveBeenCalledTimes(1);
    expect(mockPatch).toHaveBeenCalledWith("/api/v1/closet/calendar/11/worn", {
      worn: true,
    });
  });

  it("deletes a calendar entry by id", async () => {
    mockDelete.mockResolvedValue(undefined);

    await expect(deleteCalendarEntry(11)).resolves.toBeUndefined();
    expect(mockDelete).toHaveBeenCalledTimes(1);
    expect(mockDelete).toHaveBeenCalledWith("/api/v1/closet/calendar/11");
  });

  it("propagates errors from the api client", async () => {
    const error = { status: 404, code: "NOT_FOUND", title: "Not found" };
    mockGet.mockRejectedValueOnce(error);
    mockPost.mockRejectedValueOnce(error);
    mockPatch.mockRejectedValueOnce(error);
    mockDelete.mockRejectedValueOnce(error);
    mockDelete.mockRejectedValueOnce(error);

    await expect(fetchClosetOverview()).rejects.toBe(error);
    await expect(
      addClosetItem({ name: "X", category: "top" }),
    ).rejects.toBe(error);
    await expect(deleteClosetItem(5)).rejects.toBe(error);
    await expect(toggleCalendarWorn(11, true)).rejects.toBe(error);
    await expect(deleteCalendarEntry(11)).rejects.toBe(error);
  });
});
