package com.snidel.store.lookbook.controller;

import com.snidel.store.catalog.domain.EditLabel;
import com.snidel.store.lookbook.dto.response.LookbookItemResponse;
import com.snidel.store.lookbook.dto.response.LookbookResponse;
import com.snidel.store.lookbook.service.UserLookbookService;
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

import java.math.BigDecimal;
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

@WebMvcTest(controllers = LookbookController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class LookbookControllerTest {

    private static final String SHARE_SLUG = "my-select-abc123";
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserLookbookService lookbookService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static LookbookResponse response() {
        return new LookbookResponse(
                50L,
                SHARE_SLUG,
                "My Select",
                "desc",
                "1023",
                "Nguyen An",
                5,
                true,
                List.of(new LookbookItemResponse(
                        1L, "ao-tweed", "Áo tweed", new BigDecimal("1000000"),
                        "1023", EditLabel.ASA_EDIT, "https://cdn/1.jpg", "note", 0)),
                new BigDecimal("1000000"),
                CREATED_AT
        );
    }

    @Test
    void getMine_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/lookbooks/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(lookbookService);
    }

    @Test
    void getMine_withToken_returns200() throws Exception {
        when(lookbookService.getMine("fire-uid-1")).thenReturn(List.of(response()));

        mockMvc.perform(get("/api/v1/lookbooks/me")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].shareSlug").value(SHARE_SLUG))
                .andExpect(jsonPath("$[0].isPublic").value(true));
    }

    @Test
    void getShared_withoutToken_returns200() throws Exception {
        when(lookbookService.getByShareSlug(SHARE_SLUG)).thenReturn(response());

        mockMvc.perform(get("/api/v1/lookbooks/{shareSlug}", SHARE_SLUG))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("My Select"))
                .andExpect(jsonPath("$.viewCount").value(5))
                .andExpect(jsonPath("$.items[0].slug").value("ao-tweed"));
    }

    @Test
    void getShared_missing_returns404ProblemDetail() throws Exception {
        when(lookbookService.getByShareSlug("missing"))
                .thenThrow(new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."));

        mockMvc.perform(get("/api/v1/lookbooks/{shareSlug}", "missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LOOKBOOK_NOT_FOUND"));
    }

    @Test
    void create_withoutToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/lookbooks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"My Select","productIds":[1,2]}
                                """))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(lookbookService);
    }

    @Test
    void create_withToken_returns201() throws Exception {
        when(lookbookService.create(eq("fire-uid-1"), any())).thenReturn(response());

        mockMvc.perform(post("/api/v1/lookbooks")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"My Select","editionCode":"1023","productIds":[1,2],"notes":{"1":"note"}}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shareSlug").value(SHARE_SLUG));
    }

    @Test
    void create_invalidBody_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/lookbooks")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"My Select","editionCode":"9999","productIds":[1]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(lookbookService);
    }

    @Test
    void delete_withoutToken_returns401() throws Exception {
        mockMvc.perform(delete("/api/v1/lookbooks/{id}", 50L))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(lookbookService);
    }

    @Test
    void delete_withToken_returns204() throws Exception {
        mockMvc.perform(delete("/api/v1/lookbooks/{id}", 50L)
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isNoContent());
        verify(lookbookService).delete("fire-uid-1", 50L);
    }

    @Test
    void delete_notOwner_returns404() throws Exception {
        doThrow(new NotFoundException("LOOKBOOK_NOT_FOUND", "Không tìm thấy lookbook."))
                .when(lookbookService).delete("fire-uid-1", 50L);

        mockMvc.perform(delete("/api/v1/lookbooks/{id}", 50L)
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LOOKBOOK_NOT_FOUND"));
    }
}
