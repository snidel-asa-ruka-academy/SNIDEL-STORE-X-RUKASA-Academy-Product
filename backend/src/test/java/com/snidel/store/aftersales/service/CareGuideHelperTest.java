package com.snidel.store.aftersales.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CareGuideHelperTest {

    @Test
    void tweedProduct_returnsTweedGuide() {
        CareGuideHelper.CareGuide guide = CareGuideHelper.guideFor("Áo tweed greige");

        assertThat(guide.materialKey()).isEqualTo("tweed");
        assertThat(guide.steps()).hasSize(3);
        assertThat(guide.summary()).contains("Tweed").contains("Giặt khô");
    }

    @Test
    void silkProduct_returnsSilkGuide() {
        CareGuideHelper.CareGuide lua = CareGuideHelper.guideFor("Đầm lụa dáng dài");
        CareGuideHelper.CareGuide satin = CareGuideHelper.guideFor("Chân váy SATIN đen");

        assertThat(lua.materialKey()).isEqualTo("silk");
        assertThat(satin.materialKey()).isEqualTo("silk");
        assertThat(lua.summary()).contains("Lụa / satin");
    }

    @Test
    void woolKnitProduct_returnsWoolGuide() {
        assertThat(CareGuideHelper.guideFor("Áo len cổ tròn").materialKey()).isEqualTo("wool");
        assertThat(CareGuideHelper.guideFor("Cardigan dệt kim").materialKey()).isEqualTo("wool");
        assertThat(CareGuideHelper.guideFor("Áo khoác teddy").materialKey()).isEqualTo("wool");
        assertThat(CareGuideHelper.guideFor("Wool blend coat").materialKey()).isEqualTo("wool");
    }

    @Test
    void coatProduct_returnsCoatGuide_andTrenchIsNotMatchedAsLace() {
        CareGuideHelper.CareGuide da = CareGuideHelper.guideFor("Áo dạ nâu");
        CareGuideHelper.CareGuide trench = CareGuideHelper.guideFor("Trench coat be");

        assertThat(da.materialKey()).isEqualTo("coat");
        assertThat(trench.materialKey()).isEqualTo("coat");
        assertThat(trench.summary()).doesNotContain("Ren / lace");
    }

    @Test
    void laceProduct_returnsLaceGuide() {
        CareGuideHelper.CareGuide guide = CareGuideHelper.guideFor("Áo ren trắng");

        assertThat(guide.materialKey()).isEqualTo("lace");
        assertThat(guide.summary()).contains("Ren / lace");
    }

    @Test
    void leatherProduct_returnsLeatherGuide() {
        assertThat(CareGuideHelper.guideFor("Giày da cao gót").materialKey()).isEqualTo("leather");
        assertThat(CareGuideHelper.guideFor("Túi da mini").materialKey()).isEqualTo("leather");
        assertThat(CareGuideHelper.guideFor("Suede ankle boots").materialKey()).isEqualTo("leather");
    }

    @Test
    void unknownMaterial_returnsDefaultGuide() {
        CareGuideHelper.CareGuide guide = CareGuideHelper.guideFor("Áo thun cotton basic");

        assertThat(guide.materialKey()).isEqualTo("default");
        assertThat(guide.summary()).contains("Cotton / tổng hợp");
    }

    @Test
    void descriptionKeywordIsUsedWhenNameHasNoMaterial() {
        CareGuideHelper.CareGuide guide = CareGuideHelper.guideFor("Áo thanh lịch", "Chất liệu tweed cao cấp");

        assertThat(guide.materialKey()).isEqualTo("tweed");
    }

    @Test
    void nullOrBlankInput_returnsDefaultGuide() {
        assertThat(CareGuideHelper.guideFor(null).materialKey()).isEqualTo("default");
        assertThat(CareGuideHelper.guideFor("  ").materialKey()).isEqualTo("default");
    }

    @Test
    void allGuides_coversEveryMaterialGroupDeterministically() {
        assertThat(CareGuideHelper.allGuides())
                .extracting(CareGuideHelper.CareGuide::materialKey)
                .containsExactly("leather", "lace", "tweed", "silk", "wool", "coat", "default");
        assertThat(CareGuideHelper.allGuides()).isEqualTo(CareGuideHelper.allGuides());
    }
}
