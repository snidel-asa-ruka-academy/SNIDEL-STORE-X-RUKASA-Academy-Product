package com.snidel.store.gift.controller;

import com.snidel.store.gift.dto.response.GiftCardResponse;
import com.snidel.store.gift.dto.response.GiftCreatedResponse;
import com.snidel.store.gift.dto.response.GiftVariantResponse;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentSessionResponse;
import com.snidel.store.gift.service.GiftService;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = GiftController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class GiftControllerTest {

    private static final String TOKEN = "gift_0123456789abcdef";
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GiftService giftService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static GiftCardResponse cardResponse() {
        return new GiftCardResponse(
                TOKEN,
                "Nguyen An",
                "Tran Binh",
                "Chúc mừng sinh nhật",
                "Áo tweed",
                "ao-tweed",
                "https://cdn/1.jpg",
                "1023",
                GiftService.STATUS_PENDING_CLAIM,
                List.of(new GiftVariantResponse(11L, "Kem", "#F5F0E6", "M", 5)),
                null,
                CREATED_AT,
                "1023",
                true,
                false,
                null
        );
    }

    private static GiftCreatedResponse createdResponse() {
        return new GiftCreatedResponse(TOKEN, GiftService.STATUS_PENDING_CLAIM, "Áo tweed", "Tran Binh", CREATED_AT);
    }

    @Test
    void createGift_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/gifts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"senderName":"Nguyen An","recipientName":"Tran Binh","productSlug":"ao-tweed"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(giftService);
    }

    @Test
    void createGift_withToken_returns201() throws Exception {
        when(giftService.createGift(eq("fire-uid-1"), any())).thenReturn(createdResponse());

        mockMvc.perform(post("/api/v1/gifts")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"senderName":"Nguyen An","recipientName":"Tran Binh","giftMessage":"Chúc mừng","productSlug":"ao-tweed","editionCode":"1023"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.giftToken").value(TOKEN))
                .andExpect(jsonPath("$.status").value(GiftService.STATUS_PENDING_CLAIM))
                .andExpect(jsonPath("$.productName").value("Áo tweed"))
                .andExpect(jsonPath("$.recipientName").value("Tran Binh"));
    }

    @Test
    void createGift_prepaid_returns201WithPaymentSessionAndOrderCode() throws Exception {
        PaymentSessionResponse session = new PaymentSessionResponse(
                PaymentMethod.SEPAY, true, "https://checkout", java.util.Map.of());
        GiftCreatedResponse prepaid = new GiftCreatedResponse(
                TOKEN,
                GiftService.STATUS_PENDING_PAYMENT,
                "Áo tweed",
                "Tran Binh",
                CREATED_AT,
                "1201",
                GiftService.PAYMENT_UNPAID,
                "SO-2026-ABCDEFGH",
                new java.math.BigDecimal("1500000"),
                CREATED_AT.plusSeconds(86400),
                null,
                session);
        when(giftService.createGift(eq("fire-uid-1"), any())).thenReturn(prepaid);

        mockMvc.perform(post("/api/v1/gifts")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"senderName":"Nguyen An","recipientName":"Tran Binh","productSlug":"ao-tweed","cardTheme":"1201","prepaid":true,"scheduledSendAt":"2026-12-02T10:00:00Z"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(GiftService.STATUS_PENDING_PAYMENT))
                .andExpect(jsonPath("$.paymentStatus").value(GiftService.PAYMENT_UNPAID))
                .andExpect(jsonPath("$.cardTheme").value("1201"))
                .andExpect(jsonPath("$.orderCode").value("SO-2026-ABCDEFGH"))
                .andExpect(jsonPath("$.amountSnapshot").value(1500000))
                .andExpect(jsonPath("$.paymentSession.checkoutUrl").value("https://checkout"))
                .andExpect(jsonPath("$.paymentSession.provider").value("SEPAY"));
    }

    @Test
    void createGift_invalidBody_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/gifts")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"senderName":"","recipientName":"Tran Binh","productSlug":"ao-tweed"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(giftService);
    }

    @Test
    void listMyGifts_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/gifts/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(giftService);
    }

    @Test
    void listMyGifts_withToken_returns200() throws Exception {
        when(giftService.getMyGifts("fire-uid-1")).thenReturn(List.of(createdResponse()));

        mockMvc.perform(get("/api/v1/gifts/me")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].giftToken").value(TOKEN))
                .andExpect(jsonPath("$[0].recipientName").value("Tran Binh"));
    }

    @Test
    void getGiftCard_withoutToken_returns200WithZeroPriceFields() throws Exception {
        when(giftService.getGiftCard(TOKEN)).thenReturn(cardResponse());

        MvcResult result = mockMvc.perform(get("/api/v1/gifts/{token}", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.giftToken").value(TOKEN))
                .andExpect(jsonPath("$.senderName").value("Nguyen An"))
                .andExpect(jsonPath("$.productSlug").value("ao-tweed"))
                .andExpect(jsonPath("$.availableVariants[0].id").value(11))
                .andExpect(jsonPath("$.availableVariants[0].stock").value(5))
                .andExpect(jsonPath("$.availableVariants[0].price").doesNotExist())
                .andExpect(jsonPath("$.price").doesNotExist())
                .andExpect(jsonPath("$.basePrice").doesNotExist())
                .andExpect(jsonPath("$.amountSnapshot").doesNotExist())
                .andExpect(jsonPath("$.paymentStatus").doesNotExist())
                .andExpect(jsonPath("$.orderCode").doesNotExist())
                .andExpect(jsonPath("$.claimable").value(true))
                .andExpect(jsonPath("$.notReadyYet").value(false))
                .andReturn();

        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body.toLowerCase(Locale.ROOT)).doesNotContain("price");
    }

    @Test
    void getGiftCard_missing_returns404ProblemDetail() throws Exception {
        when(giftService.getGiftCard("missing"))
                .thenThrow(new NotFoundException("GIFT_NOT_FOUND", "Không tìm thấy thiệp quà tặng."));

        mockMvc.perform(get("/api/v1/gifts/{token}", "missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GIFT_NOT_FOUND"));
    }

    @Test
    void claimGift_withoutToken_returns200() throws Exception {
        when(giftService.claimGift(eq(TOKEN), any())).thenReturn(cardResponse());

        mockMvc.perform(post("/api/v1/gifts/{token}/claim", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"variantId":11,"recipientPhone":"0901234567","shippingAddress":"12 Le Loi, Q1"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.giftToken").value(TOKEN))
                .andExpect(jsonPath("$.availableVariants[0].price").doesNotExist());
    }

    @Test
    void claimGift_invalidBody_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/gifts/{token}/claim", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"variantId":null,"recipientPhone":"0901234567","shippingAddress":"12 Le Loi"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(giftService);
    }

    @Test
    void claimGift_alreadyClaimed_returns409() throws Exception {
        when(giftService.claimGift(eq(TOKEN), any()))
                .thenThrow(new ConflictException("GIFT_ALREADY_CLAIMED", "Thiệp quà này đã được nhận."));

        mockMvc.perform(post("/api/v1/gifts/{token}/claim", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"variantId":11,"recipientPhone":"0901234567","shippingAddress":"12 Le Loi"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GIFT_ALREADY_CLAIMED"));
    }
}
