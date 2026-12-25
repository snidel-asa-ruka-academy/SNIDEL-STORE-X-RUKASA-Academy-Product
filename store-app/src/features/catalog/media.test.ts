import type { ProductImage } from "@/types/api";

import { resolveProductGallery, resolveProductImageSource } from "./media";

const g = globalThis as { __DEV__?: boolean };
const originalDev = g.__DEV__;

afterEach(() => {
  g.__DEV__ = originalDev;
});

const img = (imageUrl: string, displayOrder: number): ProductImage => ({
  id: displayOrder,
  imageUrl,
  isPrimary: displayOrder === 1,
  displayOrder,
});

describe("resolveProductImageSource", () => {
  it("passes a real URL through in dev and production", () => {
    for (const dev of [true, false]) {
      g.__DEV__ = dev;
      expect(resolveProductImageSource("holiday-cable-knit-cardigan", "https://cdn.example.com/a.jpg")).toEqual({
        uri: "https://cdn.example.com/a.jpg",
      });
    }
  });

  it("returns undefined in production for placeholder or missing URLs", () => {
    g.__DEV__ = false;
    expect(
      resolveProductImageSource("holiday-cable-knit-cardigan", "https://snidel.com/assets/placeholder.jpg"),
    ).toBeUndefined();
    expect(resolveProductImageSource("satin-bias-pleated-skirt", null)).toBeUndefined();
    expect(resolveProductImageSource("ribbon-tweed-mini-dress", undefined)).toBeUndefined();
  });

  it("still resolves local fallback in dev for placeholder or missing URLs", () => {
    g.__DEV__ = true;
    expect(
      resolveProductImageSource("holiday-cable-knit-cardigan", "https://snidel.com/assets/placeholder.jpg"),
    ).toBeDefined();
    expect(resolveProductImageSource("satin-bias-pleated-skirt", null)).toBeDefined();
  });
});

describe("resolveProductGallery", () => {
  const realImages = [img("https://cdn.example.com/2.jpg", 2), img("https://cdn.example.com/1.jpg", 1)];

  it("returns sorted real images in dev and production", () => {
    for (const dev of [true, false]) {
      g.__DEV__ = dev;
      const gallery = resolveProductGallery("holiday-cable-knit-cardigan", realImages);
      expect(gallery.map((item) => item.source)).toEqual([
        { uri: "https://cdn.example.com/1.jpg" },
        { uri: "https://cdn.example.com/2.jpg" },
      ]);
    }
  });

  it("returns [] in production when only placeholders or no images exist", () => {
    g.__DEV__ = false;
    expect(
      resolveProductGallery("holiday-cable-knit-cardigan", [img("https://snidel.com/assets/placeholder.jpg", 1)]),
    ).toEqual([]);
    expect(resolveProductGallery("satin-bias-pleated-skirt", [])).toEqual([]);
  });

  it("falls back to local gallery in dev when no real images exist", () => {
    g.__DEV__ = true;
    const gallery = resolveProductGallery("satin-bias-pleated-skirt", [
      img("https://snidel.com/assets/placeholder.jpg", 1),
    ]);
    expect(gallery.length).toBeGreaterThan(0);
  });
});
