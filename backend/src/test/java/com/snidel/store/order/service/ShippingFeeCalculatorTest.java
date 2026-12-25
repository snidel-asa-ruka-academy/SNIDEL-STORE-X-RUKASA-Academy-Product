package com.snidel.store.order.service;

import com.snidel.store.order.domain.ShippingMethod;
import com.snidel.store.order.dto.response.ShippingQuoteResponse;
import com.snidel.store.shared.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShippingFeeCalculatorTest {

    private final ShippingFeeCalculator calculator = new ShippingFeeCalculator();

    private static final BigDecimal BELOW_THRESHOLD = new BigDecimal("1999999");
    private static final BigDecimal AT_THRESHOLD = new BigDecimal("2000000");

    @Test
    void innerCityStandard_fee25k_andEstimatedDays() {
        ShippingQuoteResponse quote = calculator.quote(BELOW_THRESHOLD, "Quận 1, TP. Hồ Chí Minh", ShippingMethod.STANDARD);
        assertThat(quote.zone()).isEqualTo("INNER_CITY");
        assertThat(quote.shippingFee()).isEqualByComparingTo("25000");
        assertThat(quote.estimatedDays()).isEqualTo("2–3 ngày");
        assertThat(quote.qualifiesForFreeShipping()).isFalse();
        assertThat(quote.freeShippingThreshold()).isEqualByComparingTo("2000000");
    }

    @Test
    void provinceStandard_fee35k() {
        ShippingQuoteResponse quote = calculator.quote(BELOW_THRESHOLD, "Đà Nẵng", ShippingMethod.STANDARD);
        assertThat(quote.zone()).isEqualTo("PROVINCE");
        assertThat(quote.shippingFee()).isEqualByComparingTo("35000");
        assertThat(quote.estimatedDays()).isEqualTo("3–5 ngày");
    }

    @Test
    void standardAtThreshold_isFree_inAnyZone() {
        assertThat(calculator.quote(AT_THRESHOLD, "Hà Nội", ShippingMethod.STANDARD).shippingFee()).isEqualByComparingTo("0");
        assertThat(calculator.quote(AT_THRESHOLD, "Cà Mau", ShippingMethod.STANDARD).shippingFee()).isEqualByComparingTo("0");
        assertThat(calculator.quote(AT_THRESHOLD, "Hà Nội", ShippingMethod.STANDARD).qualifiesForFreeShipping()).isTrue();
    }

    @Test
    void express_fee55k_regardlessOfZoneOrSubtotal_neverAutoFreeship() {
        assertThat(calculator.quote(AT_THRESHOLD, "TP. Hồ Chí Minh", ShippingMethod.EXPRESS).shippingFee())
                .isEqualByComparingTo("55000");
        assertThat(calculator.quote(BELOW_THRESHOLD, "Hà Nội", ShippingMethod.EXPRESS).shippingFee())
                .isEqualByComparingTo("55000");
        assertThat(calculator.quote(BELOW_THRESHOLD, "TP. Hồ Chí Minh", ShippingMethod.EXPRESS).estimatedDays())
                .isEqualTo("1–2 ngày");
        assertThat(calculator.quote(AT_THRESHOLD, "TP. Hồ Chí Minh", ShippingMethod.EXPRESS).qualifiesForFreeShipping())
                .isFalse();
    }

    @Test
    void zoneDetection_matchesDiacriticStrippedVariants() {
        assertThat(calculator.resolveZone("hồ chí minh")).isEqualTo(ShippingFeeCalculator.Zone.INNER_CITY);
        assertThat(calculator.resolveZone("Ho Chi Minh")).isEqualTo(ShippingFeeCalculator.Zone.INNER_CITY);
        assertThat(calculator.resolveZone("TP HCM")).isEqualTo(ShippingFeeCalculator.Zone.INNER_CITY);
        assertThat(calculator.resolveZone("TPHCM")).isEqualTo(ShippingFeeCalculator.Zone.INNER_CITY);
        assertThat(calculator.resolveZone("Sài Gòn")).isEqualTo(ShippingFeeCalculator.Zone.INNER_CITY);
        assertThat(calculator.resolveZone("saigon")).isEqualTo(ShippingFeeCalculator.Zone.INNER_CITY);
        assertThat(calculator.resolveZone("Hà Nội")).isEqualTo(ShippingFeeCalculator.Zone.INNER_CITY);
        assertThat(calculator.resolveZone("Ha Noi")).isEqualTo(ShippingFeeCalculator.Zone.INNER_CITY);
        assertThat(calculator.resolveZone("HANOI")).isEqualTo(ShippingFeeCalculator.Zone.INNER_CITY);
        assertThat(calculator.resolveZone("72 Lê Thanh Ton, Q1, HCM")).isEqualTo(ShippingFeeCalculator.Zone.INNER_CITY);
    }

    @Test
    void zoneDetection_wordBoundarySafe_noFalseSubstringMatches() {
        // "hn" chỉ khớp khi là từ độc lập, không phải chuỗi con
        assertThat(calculator.resolveZone("Phường Phu Nhuan, HN")).isEqualTo(ShippingFeeCalculator.Zone.INNER_CITY);
        assertThat(calculator.resolveZone("Chuyện hay, Bonne Annee")).isEqualTo(ShippingFeeCalculator.Zone.PROVINCE);
        assertThat(calculator.resolveZone("Thành phố Người Nguoi")).isEqualTo(ShippingFeeCalculator.Zone.PROVINCE);
        assertThat(calculator.resolveZone("Vĩnh Hnchau")).isEqualTo(ShippingFeeCalculator.Zone.PROVINCE);
        // Địa chỉ tỉnh vô tình chứa "hcm" không phải từ độc lập
        assertThat(calculator.resolveZone("Quảng Ngãi")).isEqualTo(ShippingFeeCalculator.Zone.PROVINCE);
        assertThat(calculator.resolveZone(null)).isEqualTo(ShippingFeeCalculator.Zone.PROVINCE);
        assertThat(calculator.resolveZone("   ")).isEqualTo(ShippingFeeCalculator.Zone.PROVINCE);
    }

    @Test
    void method_fromNullable_defaultsBlankToStandard_andRejectsInvalid() {
        assertThat(ShippingMethod.fromNullable(null)).isEqualTo(ShippingMethod.STANDARD);
        assertThat(ShippingMethod.fromNullable("  ")).isEqualTo(ShippingMethod.STANDARD);
        assertThat(ShippingMethod.fromNullable("express")).isEqualTo(ShippingMethod.EXPRESS);
        assertThat(ShippingMethod.fromNullable("STANDARD")).isEqualTo(ShippingMethod.STANDARD);
        assertThatThrownBy(() -> ShippingMethod.fromNullable("SUPER_FAST"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void calculateShippingFee_matchesQuote() {
        assertThat(calculator.calculateShippingFee(BELOW_THRESHOLD, "Hà Nội", ShippingMethod.STANDARD))
                .isEqualByComparingTo("25000");
        assertThat(calculator.calculateShippingFee(BELOW_THRESHOLD, "Bến Tre", ShippingMethod.STANDARD))
                .isEqualByComparingTo("35000");
    }
}
