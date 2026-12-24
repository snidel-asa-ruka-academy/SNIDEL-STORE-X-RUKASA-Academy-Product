package com.snidel.store.aftersales.service;

import java.util.List;
import java.util.Locale;

/**
 * Deterministic Vietnamese care-guide rules derived from product name/description keywords.
 * Used both by the storefront care card and by the AI Stylist catalog context.
 */
public final class CareGuideHelper {

    public record CareGuide(String materialKey, String materialLabel, List<String> steps) {

        public String summary() {
            return materialLabel + ": " + String.join(" ", steps);
        }
    }

    private record Rule(String key, String label, List<String> keywords, List<String> steps) {
        boolean matches(String text) {
            for (String keyword : keywords) {
                if (containsKeyword(text, keyword)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final List<Rule> RULES = List.of(
            new Rule(
                    "leather",
                    "Da / suede / boots / túi da",
                    List.of("da thuộc", "da lộn", "da mềm", "giày da", "túi da", "ví da",
                            "thắt lưng da", "suede", "leather", "boots", "boot", "bag", "clutch"),
                    List.of(
                            "Không giặt nước; lau bề mặt bằng khăn khô hoặc ẩm nhẹ, tránh ngâm và để ướt lâu.",
                            "Để khô tự nhiên nơi thoáng mát, không dùng máy sấy hay nguồn nhiệt cao.",
                            "Dưỡng da định kỳ; cất trong túi vải thoáng và nhồi giấy để giữ form."
                    )
            ),
            new Rule(
                    "lace",
                    "Ren / lace",
                    List.of("ren", "lace"),
                    List.of(
                            "Giặt tay nhẹ bằng nước lạnh (≤30°C), cho vào túi lưới và không ngâm lâu.",
                            "Không vắt xoắn, không sấy; phơi ngang hoặc treo nhẹ trong bóng râm.",
                            "Ủi có khăn lót ở nhiệt độ thấp, tránh ủi trực tiếp lên họa tiết ren."
                    )
            ),
            new Rule(
                    "tweed",
                    "Tweed",
                    List.of("tweed"),
                    List.of(
                            "Giặt khô hoặc giặt tay nhẹ bằng nước lạnh (≤30°C) với nước giặt dịu nhẹ.",
                            "Không vắt mạnh, không sấy nhiệt; ép khăn khô thấm nước rồi phơi ngang trong bóng râm.",
                            "Ủi hơi nước ở nhiệt độ thấp hoặc dùng khăn lót, tránh kéo giãn bề mặt vải."
                    )
            ),
            new Rule(
                    "silk",
                    "Lụa / satin",
                    List.of("lụa", "satin", "silk", "voan"),
                    List.of(
                            "Chỉ giặt tay bằng nước lạnh (≤30°C) với nước giặt chuyên cho lụa, không ngâm lâu.",
                            "Không vắt xoắn; lộn trái, phơi ngang trong bóng râm để tránh ố vàng.",
                            "Ủi mặt trái ở nhiệt độ thấp khi còn ẩm nhẹ; tránh nước hoa và nhiệt trực tiếp."
                    )
            ),
            new Rule(
                    "wool",
                    "Len / wool / knit / cardigan / teddy",
                    List.of("len", "wool", "knit", "cardigan", "teddy", "dệt kim", "angora", "cashmere"),
                    List.of(
                            "Không giặt máy thường; giặt tay nhẹ nước lạnh (≤30°C) với nước giặt cho len hoặc giặt khô.",
                            "Không vắt xoắn, không treo móc; ép khăn khô rồi phơi ngang để giữ form.",
                            "Gấp gọn, bảo quản kèm hạt chống mối; ủi hơi nước nhẹ ở nhiệt độ thấp."
                    )
            ),
            new Rule(
                    "coat",
                    "Dạ / coat / trench",
                    List.of("dạ", "coat", "trench", "blazer", "măng tô", "jacket"),
                    List.of(
                            "Nên giặt khô cho áo dạ/trench để giữ phom và lớp phủ; tránh giặt máy.",
                            "Lau cục bộ bằng khăn ẩm khi có vết bẩn, phơi nơi thoáng mát, không sấy.",
                            "Treo móc áo có vai rộng, ủi hơi ở nhiệt độ thấp với khăn lót."
                    )
            ),
            new Rule(
                    "default",
                    "Cotton / tổng hợp (mặc định)",
                    List.of(),
                    List.of(
                            "Giặt máy chế độ nhẹ/delicate bằng nước lạnh (≤30°C), lộn trái và nên dùng túi giặt.",
                            "Không tẩy mạnh, không sấy nhiệt cao; phơi trong bóng râm để giữ màu.",
                            "Ủi ở nhiệt độ thấp đến trung bình tùy nhãn sản phẩm."
                    )
            )
    );

    private CareGuideHelper() {
    }

    public static CareGuide guideFor(String productName) {
        return guideFor(productName, null);
    }

    public static CareGuide guideFor(String productName, String description) {
        String text = normalize(productName) + " " + normalize(description);
        for (Rule rule : RULES) {
            if (!rule.keywords().isEmpty() && rule.matches(text)) {
                return new CareGuide(rule.key(), rule.label(), rule.steps());
            }
        }
        Rule fallback = RULES.get(RULES.size() - 1);
        return new CareGuide(fallback.key(), fallback.label(), fallback.steps());
    }

    public static List<CareGuide> allGuides() {
        return RULES.stream()
                .map(rule -> new CareGuide(rule.key(), rule.label(), rule.steps()))
                .toList();
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).trim();
    }

    private static boolean containsKeyword(String text, String keyword) {
        if (text.isEmpty() || keyword.isEmpty()) {
            return false;
        }
        int index = text.indexOf(keyword);
        while (index >= 0) {
            int end = index + keyword.length();
            boolean startOk = index == 0 || !Character.isLetterOrDigit(text.charAt(index - 1));
            boolean endOk = end == text.length() || !Character.isLetterOrDigit(text.charAt(end));
            if (startOk && endOk) {
                return true;
            }
            index = text.indexOf(keyword, index + 1);
        }
        return false;
    }
}
