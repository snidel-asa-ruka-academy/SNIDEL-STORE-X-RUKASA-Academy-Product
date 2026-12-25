package com.snidel.store.fitcheck.controller;

import com.snidel.store.fitcheck.dto.response.FitCheckRoomResponse;
import com.snidel.store.fitcheck.service.FitCheckService;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = FitCheckController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class FitCheckControllerTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FitCheckService fitCheckService;
    @MockitoBean
    private GuestOrderRateLimiter rateLimiter;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static FitCheckRoomResponse response() {
        return new FitCheckRoomResponse(
                "FC-ABC234",
                "Chốt đồ cuối tuần",
                "Nguyen An",
                List.of(new FitCheckRoomResponse.FitCheckProductResponse(
                        "ao-tweed", "Áo tweed", new BigDecimal("1000000"),
                        "https://cdn/1.jpg", "1023", 2L)),
                List.of(new FitCheckRoomResponse.FitCheckVoteResponse(
                        "ao-tweed", "Tran Binh", "BEST_PICK", "Đẹp quá", CREATED_AT)),
                CREATED_AT
        );
    }

    @Test
    void createRoom_withoutToken_returns201() throws Exception {
        when(fitCheckService.createRoom(any())).thenReturn(response());

        mockMvc.perform(post("/api/v1/fit-check")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Chốt đồ cuối tuần","creatorName":"Nguyen An",
                                 "productSlugs":["ao-tweed","quan-jean"]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roomCode").value("FC-ABC234"))
                .andExpect(jsonPath("$.products[0].slug").value("ao-tweed"))
                .andExpect(jsonPath("$.products[0].voteCount").value(2));
    }

    @Test
    void createRoom_invalidPayload_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/fit-check")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"ab","creatorName":"Nguyen An","productSlugs":["ao-tweed"]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(fitCheckService);
    }

    @Test
    void createRoom_rateLimited_returns429() throws Exception {
        when(fitCheckService.createRoom(any())).thenReturn(response());
        org.mockito.Mockito.doThrow(new com.snidel.store.shared.exception.TooManyRequestsException(30))
                .when(rateLimiter).assertAllowed(any());

        mockMvc.perform(post("/api/v1/fit-check")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Chốt đồ cuối tuần","creatorName":"Nguyen An",
                                 "productSlugs":["ao-tweed","quan-jean"]}
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void getRoom_withoutToken_returns200() throws Exception {
        when(fitCheckService.getRoom("FC-ABC234")).thenReturn(response());

        mockMvc.perform(get("/api/v1/fit-check/FC-ABC234"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Chốt đồ cuối tuần"))
                .andExpect(jsonPath("$.creatorName").value("Nguyen An"))
                .andExpect(jsonPath("$.votes[0].reaction").value("BEST_PICK"));
    }

    @Test
    void getRoom_missing_returns404ProblemDetail() throws Exception {
        when(fitCheckService.getRoom("FC-MISSING"))
                .thenThrow(new NotFoundException("FIT_CHECK_ROOM_NOT_FOUND", "Không tìm thấy phòng fit-check."));

        mockMvc.perform(get("/api/v1/fit-check/FC-MISSING"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FIT_CHECK_ROOM_NOT_FOUND"));
    }

    @Test
    void castVote_withoutToken_returns200() throws Exception {
        when(fitCheckService.castVote(eq("FC-ABC234"), any())).thenReturn(response());

        mockMvc.perform(post("/api/v1/fit-check/FC-ABC234/votes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productSlug":"ao-tweed","voterName":"Tran Binh",
                                 "reaction":"BEST_PICK","comment":"Đẹp quá"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.votes[0].voterName").value("Tran Binh"));
    }

    @Test
    void castVote_invalidReaction_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/fit-check/FC-ABC234/votes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productSlug":"ao-tweed","voterName":"Tran Binh","reaction":"HATE"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        verifyNoInteractions(fitCheckService);
    }

    @Test
    void castVote_productOutsideRoom_returns400() throws Exception {
        when(fitCheckService.castVote(eq("FC-ABC234"), any()))
                .thenThrow(new BadRequestException(
                        "INVALID_PRODUCT_FOR_ROOM", "Sản phẩm không thuộc phòng fit-check này.", "productSlug"));

        mockMvc.perform(post("/api/v1/fit-check/FC-ABC234/votes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productSlug":"vay-da-hoi","voterName":"Tran Binh","reaction":"LOVE"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PRODUCT_FOR_ROOM"));
    }
}
