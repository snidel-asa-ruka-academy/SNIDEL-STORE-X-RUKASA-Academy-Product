package com.snidel.store.fitcheck.controller;

import com.snidel.store.fitcheck.dto.response.AdminFitCheckRoomResponse;
import com.snidel.store.fitcheck.service.FitCheckService;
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

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminFitCheckController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class AdminFitCheckControllerTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FitCheckService fitCheckService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static AdminFitCheckRoomResponse summary() {
        return new AdminFitCheckRoomResponse(
                "FC-ABC234",
                "Chốt đồ cuối tuần",
                "Nguyen An",
                2,
                3L,
                CREATED_AT
        );
    }

    @Test
    void listRooms_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/fit-check"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(fitCheckService);
    }

    @Test
    void listRooms_asStaff_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/fit-check")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(fitCheckService);
    }

    @Test
    void listRooms_asAdmin_returns200WithExpectedFields() throws Exception {
        when(fitCheckService.listAdminRooms()).thenReturn(List.of(summary()));

        mockMvc.perform(get("/api/v1/admin/fit-check")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].roomCode").value("FC-ABC234"))
                .andExpect(jsonPath("$[0].title").value("Chốt đồ cuối tuần"))
                .andExpect(jsonPath("$[0].creatorName").value("Nguyen An"))
                .andExpect(jsonPath("$[0].itemCount").value(2))
                .andExpect(jsonPath("$[0].voteCount").value(3))
                .andExpect(jsonPath("$[0].createdAt").value("2026-12-01T10:00:00Z"));
    }
}
