package com.snidel.store.catalog.controller;

import com.snidel.store.catalog.dto.response.DemandSignalsResponse;
import com.snidel.store.catalog.service.DemandSignalsService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = DemandSignalsController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class DemandSignalsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DemandSignalsService demandSignalsService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void getDemandSignals_withoutToken_returnsCountsAndNoPii() throws Exception {
        when(demandSignalsService.getDemandSignals("vay-hoa-nhi"))
                .thenReturn(new DemandSignalsResponse("vay-hoa-nhi", 4L, 77L));

        mockMvc.perform(get("/api/v1/products/vay-hoa-nhi/demand-signals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productSlug").value("vay-hoa-nhi"))
                .andExpect(jsonPath("$.waitingRestockCount").value(4))
                .andExpect(jsonPath("$.wishlistCount").value(77))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.emails").doesNotExist())
                .andExpect(jsonPath("$.subscriptions").doesNotExist());
    }

    @Test
    void getDemandSignals_unknownProduct_returns404() throws Exception {
        when(demandSignalsService.getDemandSignals("not-found"))
                .thenThrow(new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));

        mockMvc.perform(get("/api/v1/products/not-found/demand-signals"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }
}
