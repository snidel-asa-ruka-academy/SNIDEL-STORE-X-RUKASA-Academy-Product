package com.snidel.store.order.service;

import com.snidel.store.order.domain.ShippingMethod;
import com.snidel.store.order.dto.response.ShippingQuoteResponse;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

@Component
public class ShippingFeeCalculator {

    public static final BigDecimal FREE_SHIPPING_THRESHOLD = new BigDecimal("2000000");
    private static final BigDecimal INNER_CITY_STANDARD_FEE = new BigDecimal("25000");
    private static final BigDecimal PROVINCE_STANDARD_FEE = new BigDecimal("35000");
    private static final BigDecimal EXPRESS_FEE = new BigDecimal("55000");

    // Từ đã tách dấu + bỏ ký tự đ/Đ, KHÔNG gộp lại: so khớp theo token để tránh khớp sai chuỗi con.
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");

    private static final Pattern HCM = Pattern.compile(
            "(?<![\\p{L}])(ho|sai)[\\s.]?(gon|chi)(?![\\p{L}])|(?<![\\p{L}])sai[\\s.]?gon(?![\\p{L}])|(?<![\\p{L}])tp[\\s.]?hcm(?![\\p{L}])|(?<![\\p{L}])hcm(?![\\p{L}])|(?<![\\p{L}])tphcm(?![\\p{L}])");
    private static final Pattern HN = Pattern.compile(
            "(?<![\\p{L}])ha[\\s.]?noi(?![\\p{L}])|(?<![\\p{L}])hanoi(?![\\p{L}])|(?<![\\p{L}])hn(?![\\p{L}])");

    public enum Zone {
        INNER_CITY,
        PROVINCE
    }

    public ShippingQuoteResponse quote(BigDecimal subtotal, String province, ShippingMethod method) {
        Zone zone = resolveZone(province);
        BigDecimal fee = feeFor(zone, method, subtotal);
        return new ShippingQuoteResponse(
                method.name(),
                zone.name(),
                fee,
                FREE_SHIPPING_THRESHOLD,
                fee.compareTo(BigDecimal.ZERO) == 0,
                estimatedDays(zone, method)
        );
    }

    public BigDecimal calculateShippingFee(BigDecimal subtotal, String province, ShippingMethod method) {
        return feeFor(resolveZone(province), method, subtotal);
    }

    public Zone resolveZone(String provinceOrAddress) {
        String normalized = normalize(provinceOrAddress);
        if (normalized != null && (HCM.matcher(normalized).find() || HN.matcher(normalized).find())) {
            return Zone.INNER_CITY;
        }
        return Zone.PROVINCE;
    }

    private static BigDecimal feeFor(Zone zone, ShippingMethod method, BigDecimal subtotal) {
        if (method == ShippingMethod.EXPRESS) {
            return EXPRESS_FEE;
        }
        boolean freeShipping = subtotal != null
                && subtotal.compareTo(FREE_SHIPPING_THRESHOLD) >= 0;
        if (freeShipping) {
            return BigDecimal.ZERO;
        }
        return zone == Zone.INNER_CITY ? INNER_CITY_STANDARD_FEE : PROVINCE_STANDARD_FEE;
    }

    private static String estimatedDays(Zone zone, ShippingMethod method) {
        if (method == ShippingMethod.EXPRESS) {
            return "1–2 ngày";
        }
        return zone == Zone.INNER_CITY ? "2–3 ngày" : "3–5 ngày";
    }

    static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String decomposed = Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        String withoutMarks = DIACRITICS.matcher(decomposed).replaceAll("");
        return withoutMarks.replace('đ', 'd').replace('Đ', 'd');
    }
}
