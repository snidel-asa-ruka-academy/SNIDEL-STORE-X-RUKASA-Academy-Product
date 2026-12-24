package com.snidel.store.review.domain;

import com.snidel.store.review.dto.response.SizeTwinResponse;

import java.util.Locale;

/**
 * Deterministic Height-to-Hem simulator based on SNIDEL garment archetypes.
 * The relative position is expressed as a percentage from the shoulder down to the ankle.
 */
public final class HemGuideCalculator {

    public static final String GARMENT_DRESS = "DRESS";
    public static final String GARMENT_SKIRT = "SKIRT";
    public static final String GARMENT_COAT = "COAT";
    public static final String GARMENT_TOP = "TOP";
    public static final String GARMENT_ACCESSORY = "ACCESSORY";

    private static final int REFERENCE_HEIGHT_CM = 160;

    private HemGuideCalculator() {
    }

    public static SizeTwinResponse.HemGuide calculate(String productName, String categorySlug, int heightCm) {
        String garmentType = resolveGarmentType(productName, categorySlug);
        int safeHeight = Math.max(135, Math.min(195, heightCm));
        int basePct = switch (garmentType) {
            case GARMENT_DRESS -> 71;
            case GARMENT_SKIRT -> 68;
            case GARMENT_COAT -> 78;
            case GARMENT_TOP -> 48;
            default -> 0;
        };
        int relativePositionPct = basePct == 0
                ? 0
                : clamp(Math.round(basePct * (float) REFERENCE_HEIGHT_CM / safeHeight));
        return new SizeTwinResponse.HemGuide(
                garmentType,
                buildLabel(garmentType, relativePositionPct),
                relativePositionPct
        );
    }

    static String resolveGarmentType(String productName, String categorySlug) {
        String name = productName == null ? "" : productName.toLowerCase(Locale.ROOT);
        String category = categorySlug == null ? "" : categorySlug.toLowerCase(Locale.ROOT).trim();

        if (category.equals("skirts") || name.contains("chân váy") || name.contains("skirt")) {
            return GARMENT_SKIRT;
        }
        if (category.equals("dresses") || name.contains("đầm") || name.contains("váy liền") || name.contains("dress")) {
            return GARMENT_DRESS;
        }
        if (category.equals("outerwear") || name.contains("áo khoác") || name.contains("khoác")
                || name.contains("trench") || name.contains("blazer") || name.contains("coat")
                || name.contains("jacket") || name.contains("cape")) {
            return GARMENT_COAT;
        }
        if (category.equals("knitwear") || name.contains("áo") || name.contains("cardigan")
                || name.contains("knit") || name.contains("len") || name.contains("shirt")
                || name.contains("blouse") || name.contains("top")) {
            return GARMENT_TOP;
        }
        if (category.equals("shoes") || category.equals("bags") || name.contains("giày")
                || name.contains("boot") || name.contains("túi")) {
            return GARMENT_ACCESSORY;
        }
        return GARMENT_TOP;
    }

    private static String buildLabel(String garmentType, int pct) {
        return switch (garmentType) {
            case GARMENT_DRESS -> {
                if (pct < 50) yield "Ngắn, trên gối";
                if (pct < 67) yield "Ngang/trên gối nhẹ";
                if (pct < 76) yield "Qua gối nhẹ (~10 cm dưới gối)";
                if (pct < 86) yield "Qua bắp chân (midi)";
                yield "Dài chạm mắt cá (maxi)";
            }
            case GARMENT_SKIRT -> {
                if (pct < 50) yield "Chân váy ngắn, trên gối";
                if (pct < 67) yield "Chân váy ngang gối";
                if (pct < 76) yield "Chân váy qua gối nhẹ";
                if (pct < 86) yield "Chân váy midi qua bắp chân";
                yield "Chân váy dài chạm mắt cá";
            }
            case GARMENT_COAT -> {
                if (pct < 60) yield "Áo khoác dáng lửng, ngang hông";
                if (pct < 78) yield "Áo khoác dài ngang gối";
                yield "Áo khoác dài qua gối, phủ bắp chân";
            }
            case GARMENT_TOP -> {
                if (pct < 40) yield "Dáng lửng, ngang eo/hông";
                if (pct < 60) yield "Phủ hông, dáng vừa";
                yield "Dáng dài phủ hông";
            }
            default -> "Phụ kiện — không áp dụng mô phỏng gấu";
        };
    }

    private static int clamp(int value) {
        return Math.max(10, Math.min(98, value));
    }
}
