import type { ArtworkTone } from "@/components/ui";
import type { ProductImage } from "@/types/api";
import { SHOWCASE_IMAGES, type ShowcaseImageSource } from "@/ui-preview/showcaseImages";

const LOCAL_PRODUCT_GALLERY: Record<string, ShowcaseImageSource[]> = {
  "napoleon-gobelin-duo": [
    SHOWCASE_IMAGES.prodNapoleon1,
    SHOWCASE_IMAGES.prodNapoleon2,
    SHOWCASE_IMAGES.catOuterwear,
  ],
  "ribbon-tweed-mini-dress": [
    SHOWCASE_IMAGES.prodRibbon1,
    SHOWCASE_IMAGES.prodRibbon2,
    SHOWCASE_IMAGES.catDresses,
  ],
  "holiday-cable-knit-cardigan": [
    SHOWCASE_IMAGES.prodCardigan1,
    SHOWCASE_IMAGES.prodCardigan2,
    SHOWCASE_IMAGES.catKnitwear,
  ],
  "satin-bias-pleated-skirt": [
    SHOWCASE_IMAGES.prodSkirt1,
    SHOWCASE_IMAGES.prodSkirt2,
    SHOWCASE_IMAGES.catSkirts,
  ],
};

const LOCAL_CATEGORY_IMAGE: Record<string, ShowcaseImageSource> = {
  outerwear: SHOWCASE_IMAGES.catOuterwear,
  knitwear: SHOWCASE_IMAGES.catKnitwear,
  dresses: SHOWCASE_IMAGES.catDresses,
  skirts: SHOWCASE_IMAGES.catSkirts,
};

const LOCAL_TONE_MAP: Record<string, ArtworkTone> = {
  "napoleon-gobelin-duo": "ivory",
  "ribbon-tweed-mini-dress": "blush",
  "holiday-cable-knit-cardigan": "lavender",
  "satin-bias-pleated-skirt": "sky",
};

function isDevSeedPlaceholderUrl(url?: string | null): boolean {
  if (!url) return true;
  return url.startsWith("https://snidel.com/assets/");
}

function inferLocalSlug(slugOrName: string, imageUrl?: string | null): string {
  const haystack = `${slugOrName} ${imageUrl ?? ""}`.toLowerCase();
  if (haystack.includes("napoleon")) return "napoleon-gobelin-duo";
  if (haystack.includes("ribbon")) return "ribbon-tweed-mini-dress";
  if (haystack.includes("cardigan") || haystack.includes("knit")) return "holiday-cable-knit-cardigan";
  if (haystack.includes("skirt") || haystack.includes("satin")) return "satin-bias-pleated-skirt";
  return slugOrName;
}

export function resolveProductImageSource(
  slugOrName: string,
  imageUrl?: string | null,
): ShowcaseImageSource | undefined {
  if (imageUrl && !isDevSeedPlaceholderUrl(imageUrl)) {
    return { uri: imageUrl };
  }
  if (!__DEV__) {
    return undefined;
  }
  const inferred = inferLocalSlug(slugOrName, imageUrl);
  return LOCAL_PRODUCT_GALLERY[inferred]?.[0];
}

export interface ResolvedGalleryItem {
  source: ShowcaseImageSource;
  isCutout: boolean;
}

export function resolveProductGallery(
  slug: string,
  images: ProductImage[],
): ResolvedGalleryItem[] {
  const realImages = images
    .filter((img) => !isDevSeedPlaceholderUrl(img.imageUrl))
    .sort((a, b) => a.displayOrder - b.displayOrder);

  if (realImages.length > 0) {
    return realImages.map((img) => ({
      source: { uri: img.imageUrl },
      isCutout: false,
    }));
  }

  if (!__DEV__) {
    return [];
  }
  const local = LOCAL_PRODUCT_GALLERY[slug];
  if (!local) {
    return [];
  }
  return local.map((source, idx) => ({
    source,
    isCutout: idx === local.length - 1,
  }));
}

export function resolveCategoryImage(slug: string): ShowcaseImageSource | undefined {
  return LOCAL_CATEGORY_IMAGE[slug];
}

export function resolveProductTone(slug: string): ArtworkTone {
  return LOCAL_TONE_MAP[slug] ?? "ivory";
}

export function formatEditDisplay(
  editionCode?: string | null,
  editLabel?: string | null,
): string | undefined {
  const labelPart = editLabel ? editLabel.replace("_", " ") : undefined;
  if (editionCode && labelPart) {
    return `${editionCode} · ${labelPart}`;
  }
  return editionCode ?? labelPart ?? undefined;
}
