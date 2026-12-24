package com.snidel.store.closet.controller;

import com.snidel.store.closet.dto.request.CreateClosetItemRequest;
import com.snidel.store.closet.dto.response.ClosetItemResponse;
import com.snidel.store.closet.dto.response.ClosetMatchItem;
import com.snidel.store.closet.dto.response.ClosetMatchResponse;
import com.snidel.store.closet.dto.response.ClosetOverviewResponse;
import com.snidel.store.closet.dto.response.PurchasedClosetItemResponse;
import com.snidel.store.closet.service.ClosetService;
import com.snidel.store.shared.config.SecurityConfig;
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

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ClosetController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class ClosetControllerTest {

    private static final String UID = "fire-uid-1";
    private static final Instant CREATED_AT = Instant.parse("2026-12-02T09:30:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ClosetService closetService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static ClosetItemResponse customItem() {
        return new ClosetItemResponse(5L, "Cardigan len", "knitwear", "Ivory",
                "Mua ở showroom", "https://cdn.example.com/item.jpg", CREATED_AT);
    }

    @Test
    void getOverview_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/closet"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(closetService);
    }

    @Test
    void getOverview_withToken_returns200() throws Exception {
        when(closetService.getOverview(UID)).thenReturn(new ClosetOverviewResponse(
                List.of(new PurchasedClosetItemResponse(
                        10L, "Blush Shaggy Cardigan & Floral Lace Slip",
                        "blush-shaggy-cardigan-slip", "Blush", "M",
                        "https://cdn.example.com/p10.jpg", "ORD-2", CREATED_AT)),
                List.of(customItem())
        ));

        mockMvc.perform(get("/api/v1/closet")
                        .with(jwt().jwt(j -> j.subject(UID))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purchasedItems[0].productId").value(10))
                .andExpect(jsonPath("$.purchasedItems[0].productSlug")
                        .value("blush-shaggy-cardigan-slip"))
                .andExpect(jsonPath("$.purchasedItems[0].orderCode").value("ORD-2"))
                .andExpect(jsonPath("$.customItems[0].id").value(5))
                .andExpect(jsonPath("$.customItems[0].name").value("Cardigan len"));
    }

    @Test
    void addCustomItem_valid_returns201() throws Exception {
        when(closetService.addCustomItem(eq(UID), any(CreateClosetItemRequest.class)))
                .thenReturn(customItem());

        mockMvc.perform(post("/api/v1/closet")
                        .with(jwt().jwt(j -> j.subject(UID))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Cardigan len",
                                  "category": "knitwear",
                                  "colorName": "Ivory",
                                  "notes": "Mua ở showroom",
                                  "imageUrl": "https://cdn.example.com/item.jpg"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.name").value("Cardigan len"))
                .andExpect(jsonPath("$.category").value("knitwear"));
    }

    @Test
    void addCustomItem_nonHttpsImageUrl_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/closet")
                        .with(jwt().jwt(j -> j.subject(UID))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Cardigan len",
                                  "category": "knitwear",
                                  "imageUrl": "http://cdn.example.com/item.jpg"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.field").value("imageUrl"));
        verifyNoInteractions(closetService);
    }

    @Test
    void addCustomItem_blankName_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/closet")
                        .with(jwt().jwt(j -> j.subject(UID))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "  ", "category": "knitwear"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.field").value("name"));
        verifyNoInteractions(closetService);
    }

    @Test
    void deleteCustomItem_owner_returns204() throws Exception {
        mockMvc.perform(delete("/api/v1/closet/{id}", 5L)
                        .with(jwt().jwt(j -> j.subject(UID))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isNoContent());
        verify(closetService).deleteCustomItem(UID, 5L);
    }

    @Test
    void deleteCustomItem_missingOrOtherUser_returns404() throws Exception {
        doThrow(new NotFoundException("CLOSET_ITEM_NOT_FOUND",
                "Không tìm thấy món đồ trong tủ đồ."))
                .when(closetService).deleteCustomItem(UID, 5L);

        mockMvc.perform(delete("/api/v1/closet/{id}", 5L)
                        .with(jwt().jwt(j -> j.subject(UID))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CLOSET_ITEM_NOT_FOUND"));
    }

    @Test
    void findMatches_withToken_returns200() throws Exception {
        when(closetService.findMatches(UID, "belted-wool-maxi-trench"))
                .thenReturn(new ClosetMatchResponse(
                        "belted-wool-maxi-trench",
                        "Belted Wool Maxi Trench Coat",
                        List.of(new ClosetMatchItem(
                                "PURCHASED",
                                "Sheer Polka-Dot Ruffle Dress",
                                "Đầm & Váy liền",
                                "Chiếc Belted Wool Maxi Trench Coat này phối rất hài hòa cùng "
                                        + "Sheer Polka-Dot Ruffle Dress bạn đã mua.",
                                "Blush"))
                ));

        mockMvc.perform(get("/api/v1/closet/matches/{productSlug}", "belted-wool-maxi-trench")
                        .with(jwt().jwt(j -> j.subject(UID))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productSlug").value("belted-wool-maxi-trench"))
                .andExpect(jsonPath("$.productName").value("Belted Wool Maxi Trench Coat"))
                .andExpect(jsonPath("$.matches[0].source").value("PURCHASED"))
                .andExpect(jsonPath("$.matches[0].itemName")
                        .value("Sheer Polka-Dot Ruffle Dress"))
                .andExpect(jsonPath("$.matches[0].color").value("Blush"));
    }

    @Test
    void findMatches_unknownProduct_returns404() throws Exception {
        when(closetService.findMatches(UID, "missing-product"))
                .thenThrow(new NotFoundException("PRODUCT_NOT_FOUND",
                        "Không tìm thấy sản phẩm."));

        mockMvc.perform(get("/api/v1/closet/matches/{productSlug}", "missing-product")
                        .with(jwt().jwt(j -> j.subject(UID))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }
}
