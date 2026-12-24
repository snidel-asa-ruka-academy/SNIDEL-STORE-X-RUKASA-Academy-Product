package com.snidel.store.review.domain;

import com.snidel.store.review.dto.response.SizeTwinResponse;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HemGuideCalculatorTest {

    @Test
    void dressAt158cm_matchesSpecExample() {
        SizeTwinResponse.HemGuide guide = HemGuideCalculator.calculate("Váy liền hoa nhí", "dresses", 158);

        assertThat(guide.garmentType()).isEqualTo("DRESS");
        assertThat(guide.relativePositionPct()).isEqualTo(72);
        assertThat(guide.label()).contains("Qua gối nhẹ");
    }

    @Test
    void tallerHeight_lowersRelativePositionPct() {
        SizeTwinResponse.HemGuide shorter = HemGuideCalculator.calculate("Váy liền hoa nhí", "dresses", 150);
        SizeTwinResponse.HemGuide taller = HemGuideCalculator.calculate("Váy liền hoa nhí", "dresses", 175);

        assertThat(shorter.relativePositionPct()).isGreaterThan(taller.relativePositionPct());
    }

    @Test
    void detectsSkirtBeforeDressWhenNameContainsChanVay() {
        SizeTwinResponse.HemGuide guide = HemGuideCalculator.calculate("Chân váy xếp ly dáng dài", "skirts", 162);

        assertThat(guide.garmentType()).isEqualTo("SKIRT");
        assertThat(guide.label()).contains("Chân váy");
    }

    @Test
    void detectsCoatTopAndAccessoryFromCategoryOrName() {
        assertThat(HemGuideCalculator.calculate("Trench coat dáng dài", "outerwear", 165).garmentType())
                .isEqualTo("COAT");
        assertThat(HemGuideCalculator.calculate("Áo cardigan len mềm", "knitwear", 160).garmentType())
                .isEqualTo("TOP");
        SizeTwinResponse.HemGuide bag = HemGuideCalculator.calculate("Túi xách quilted", "bags", 160);
        assertThat(bag.garmentType()).isEqualTo("ACCESSORY");
        assertThat(bag.relativePositionPct()).isZero();
        assertThat(bag.label()).contains("Phụ kiện");
    }

    @Test
    void clampsExtremeHeightsIntoValidPercentageRange() {
        SizeTwinResponse.HemGuide guide = HemGuideCalculator.calculate("Áo khoác dáng dài", "outerwear", 135);

        assertThat(guide.relativePositionPct()).isBetween(10, 98);
    }
}
