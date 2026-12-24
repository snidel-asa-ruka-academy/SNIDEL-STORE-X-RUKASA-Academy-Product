package com.snidel.store.admin.controller;

import com.snidel.store.admin.dto.response.FitAlertResponse;
import com.snidel.store.admin.dto.response.MerchandisingInsightsResponse;
import com.snidel.store.admin.dto.response.RestockPriorityResponse;
import com.snidel.store.admin.service.MerchandisingInsightsService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminInsightsController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class MerchandisingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MerchandisingInsightsService merchandisingInsightsService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static MerchandisingInsightsResponse sampleInsights() {
        return new MerchandisingInsightsResponse(
                List.of(new FitAlertResponse(
                        1L, "Áo tweed", "ao-tweed", 5, 3, 1, 1,
                        "RUNS_SMALL", 60, true,
                        "Nên bổ sung ghi chú form nhỏ, khách nên tăng 1 size.")),
                List.of(new RestockPriorityResponse(
                        2L, "Váy hoa", "vay-hoa", 4, 7, 2, 15))
        );
    }

    @Test
    void merchandising_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/insights/merchandising"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(merchandisingInsightsService);
    }

    @Test
    void merchandising_asCustomer_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/insights/merchandising")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(merchandisingInsightsService);
    }

    @Test
    void merchandising_asStaff_returns200() throws Exception {
        when(merchandisingInsightsService.getInsights()).thenReturn(sampleInsights());

        mockMvc.perform(get("/api/v1/admin/insights/merchandising")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fitAlerts[0].productId").value(1))
                .andExpect(jsonPath("$.fitAlerts[0].skewType").value("RUNS_SMALL"))
                .andExpect(jsonPath("$.fitAlerts[0].skewPct").value(60))
                .andExpect(jsonPath("$.fitAlerts[0].isStrongAlert").value(true))
                .andExpect(jsonPath("$.restockPriority[0].productId").value(2))
                .andExpect(jsonPath("$.restockPriority[0].demandScore").value(15));
    }

    @Test
    void merchandising_asAdmin_returns200() throws Exception {
        when(merchandisingInsightsService.getInsights()).thenReturn(sampleInsights());

        mockMvc.perform(get("/api/v1/admin/insights/merchandising")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fitAlerts[0].totalReviews").value(5));
    }
}
