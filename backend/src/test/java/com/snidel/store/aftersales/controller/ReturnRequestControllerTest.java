package com.snidel.store.aftersales.controller;

import com.snidel.store.aftersales.domain.ReturnRequestStatus;
import com.snidel.store.aftersales.domain.ReturnRequestType;
import com.snidel.store.aftersales.dto.request.CreateReturnRequest;
import com.snidel.store.aftersales.dto.request.UpdateReturnStatusRequest;
import com.snidel.store.aftersales.dto.response.ReturnRequestResponse;
import com.snidel.store.aftersales.service.ReturnEvidenceRateLimiter;
import com.snidel.store.aftersales.service.ReturnRequestService;
import com.snidel.store.media.CloudinaryMediaService;
import com.snidel.store.media.MediaUploadResponse;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import com.snidel.store.shared.config.SecurityConfig;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.GlobalExceptionHandler;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.shared.exception.ServiceUnavailableException;
import com.snidel.store.shared.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ReturnRequestController.class, AdminReturnController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "app.cors.allowed-origins=http://localhost:5173",
        "app.firebase.project-id=snidel-store-test",
        "app.firebase.jwk-set-uri=https://example.com/jwks"
})
class ReturnRequestControllerTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReturnRequestService returnRequestService;

    @MockitoBean
    private GuestOrderRateLimiter rateLimiter;

    @MockitoBean
    private ReturnEvidenceRateLimiter returnEvidenceRateLimiter;

    @MockitoBean
    private CloudinaryMediaService cloudinaryMediaService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static final byte[] JPEG_BYTES = new byte[]{
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0, 0
    };

    private static ReturnRequestResponse response(ReturnRequestStatus status) {
        return new ReturnRequestResponse(
                500L, 100L, "ORD-2026-0001", 5L, "Áo tweed greige", "M",
                ReturnRequestType.EXCHANGE_SIZE, "L", "Chật hơn dự kiến",
                "an@example.com", "0909123456", null, null, null, status, null, CREATED_AT, CREATED_AT);
    }

    private static ReturnRequestResponse responseWithEvidence(boolean inStock, int stockCount) {
        return new ReturnRequestResponse(
                500L, 100L, "ORD-2026-0001", 5L, "Áo tweed greige", "M",
                ReturnRequestType.EXCHANGE_SIZE, "L", "Chật hơn dự kiến",
                "an@example.com", "0909123456", "https://cdn.example.com/evidence.jpg",
                inStock, stockCount, ReturnRequestStatus.PENDING, null, CREATED_AT, CREATED_AT);
    }

    @Test
    void createReturn_withoutToken_guestContactMatch_returns201() throws Exception {
        when(returnRequestService.createReturn(any(CreateReturnRequest.class), isNull()))
                .thenReturn(response(ReturnRequestStatus.PENDING));

        mockMvc.perform(post("/api/v1/returns")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderCode": "ORD-2026-0001",
                                  "orderItemId": 5,
                                  "productName": "Áo tweed greige",
                                  "currentSize": "M",
                                  "requestedType": "EXCHANGE_SIZE",
                                  "requestedSize": "L",
                                  "reason": "Chật hơn dự kiến",
                                  "contactEmail": "an@example.com"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(500))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.requestedType").value("EXCHANGE_SIZE"))
                .andExpect(jsonPath("$.requestedSize").value("L"));
    }

    @Test
    void createReturn_withCustomerToken_passesFirebaseUid() throws Exception {
        when(returnRequestService.createReturn(any(CreateReturnRequest.class), eq("fire-uid-1")))
                .thenReturn(response(ReturnRequestStatus.PENDING));

        mockMvc.perform(post("/api/v1/returns")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderCode": "ORD-2026-0001",
                                  "productName": "Áo tweed greige",
                                  "requestedType": "RETURN_REFUND",
                                  "reason": "Không vừa"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"));
        verify(returnRequestService).createReturn(any(CreateReturnRequest.class), eq("fire-uid-1"));
    }

    @Test
    void createReturn_wrongContact_returns404() throws Exception {
        when(returnRequestService.createReturn(any(CreateReturnRequest.class), isNull()))
                .thenThrow(new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng khớp với thông tin tra cứu."));

        mockMvc.perform(post("/api/v1/returns")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderCode": "ORD-2026-0001",
                                  "productName": "Áo tweed greige",
                                  "requestedType": "RETURN_REFUND",
                                  "reason": "Không vừa",
                                  "contactEmail": "other@example.com"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    @Test
    void createReturn_httpsEvidenceUrl_returnsEvidenceAndStockFields() throws Exception {
        when(returnRequestService.createReturn(any(CreateReturnRequest.class), isNull()))
                .thenReturn(responseWithEvidence(true, 5));

        mockMvc.perform(post("/api/v1/returns")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderCode": "ORD-2026-0001",
                                  "orderItemId": 5,
                                  "productName": "Áo tweed greige",
                                  "currentSize": "M",
                                  "requestedType": "EXCHANGE_SIZE",
                                  "requestedSize": "L",
                                  "reason": "Chật hơn dự kiến",
                                  "contactEmail": "an@example.com",
                                  "evidenceImageUrl": "https://cdn.example.com/evidence.jpg"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.evidenceImageUrl").value("https://cdn.example.com/evidence.jpg"))
                .andExpect(jsonPath("$.requestedSizeInStock").value(true))
                .andExpect(jsonPath("$.requestedSizeStockCount").value(5));
    }

    @Test
    void createReturn_nonHttpsEvidenceUrl_returns400InvalidEvidenceUrl() throws Exception {
        when(returnRequestService.createReturn(any(CreateReturnRequest.class), isNull()))
                .thenThrow(new BadRequestException(
                        "INVALID_EVIDENCE_URL",
                        "Link ảnh bằng chứng phải bắt đầu bằng https://.",
                        "evidenceImageUrl"));

        mockMvc.perform(post("/api/v1/returns")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderCode": "ORD-2026-0001",
                                  "productName": "Áo tweed greige",
                                  "requestedType": "EXCHANGE_SIZE",
                                  "requestedSize": "L",
                                  "reason": "Chật hơn dự kiến",
                                  "contactEmail": "an@example.com",
                                  "evidenceImageUrl": "http://cdn.example.com/evidence.jpg"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EVIDENCE_URL"));
    }

    @Test
    void createReturn_evidenceUrlTooLong_returns400ValidationError() throws Exception {
        String tooLongUrl = "https://cdn.example.com/" + "a".repeat(500);

        mockMvc.perform(post("/api/v1/returns")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderCode": "ORD-2026-0001",
                                  "productName": "Áo tweed greige",
                                  "requestedType": "RETURN_REFUND",
                                  "reason": "Không vừa",
                                  "evidenceImageUrl": "%s"
                                }
                                """.formatted(tooLongUrl)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(returnRequestService);
    }

    @Test
    void createReturn_invalidPayload_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/returns")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderCode": "", "reason": ""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(returnRequestService);
    }

    @Test
    void listReturnsForOrder_withoutToken_contactEmail_returns200() throws Exception {
        when(returnRequestService.listReturnsForOrder("ORD-2026-0001", "an@example.com", null, null))
                .thenReturn(List.of(response(ReturnRequestStatus.PENDING)));

        mockMvc.perform(get("/api/v1/orders/{orderCode}/returns", "ORD-2026-0001")
                        .param("contactEmail", "an@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(500))
                .andExpect(jsonPath("$[0].status").value("PENDING"));
    }

    @Test
    void listReturnsForOrder_wrongContact_returns404() throws Exception {
        when(returnRequestService.listReturnsForOrder("ORD-2026-0001", "other@example.com", null, null))
                .thenThrow(new NotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng khớp với thông tin tra cứu."));

        mockMvc.perform(get("/api/v1/orders/{orderCode}/returns", "ORD-2026-0001")
                        .param("contactEmail", "other@example.com"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    @Test
    void listReturnsForOrder_withCustomerToken_passesFirebaseUid() throws Exception {
        when(returnRequestService.listReturnsForOrder("ORD-2026-0001", null, null, "fire-uid-1"))
                .thenReturn(List.of(response(ReturnRequestStatus.APPROVED)));

        mockMvc.perform(get("/api/v1/orders/{orderCode}/returns", "ORD-2026-0001")
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("APPROVED"));
    }

    @Test
    void adminListReturns_asCustomer_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/returns")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(returnRequestService);
    }

    @Test
    void adminListReturns_asAdmin_returns200() throws Exception {
        when(returnRequestService.listAdminReturns(ReturnRequestStatus.PENDING))
                .thenReturn(List.of(response(ReturnRequestStatus.PENDING)));

        mockMvc.perform(get("/api/v1/admin/returns")
                        .param("status", "PENDING")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(500))
                .andExpect(jsonPath("$[0].orderCode").value("ORD-2026-0001"));
    }

    @Test
    void uploadEvidence_withCustomerToken_returns200WithImageUrlAndPublicId() throws Exception {
        when(cloudinaryMediaService.upload(any(byte[].class), eq("image/jpeg")))
                .thenReturn(new MediaUploadResponse("https://cdn.example.com/evidence.jpg", "public-1"));

        mockMvc.perform(multipart("/api/v1/returns/evidence/upload")
                        .file(new MockMultipartFile("file", "evidence.jpg", "image/jpeg", JPEG_BYTES))
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value("https://cdn.example.com/evidence.jpg"))
                .andExpect(jsonPath("$.publicId").value("public-1"));
        verify(returnEvidenceRateLimiter).assertAllowed("user:fire-uid-1");
    }

    @Test
    void uploadEvidence_cloudinaryNotConfigured_returns503() throws Exception {
        when(cloudinaryMediaService.upload(any(byte[].class), eq("image/jpeg")))
                .thenThrow(new ServiceUnavailableException(
                        "MEDIA_UPLOAD_NOT_CONFIGURED", "Chưa cấu hình Cloudinary trên máy chủ."));

        mockMvc.perform(multipart("/api/v1/returns/evidence/upload")
                        .file(new MockMultipartFile("file", "evidence.jpg", "image/jpeg", JPEG_BYTES))
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MEDIA_UPLOAD_NOT_CONFIGURED"));
    }

    @Test
    void uploadEvidence_rateLimited_returns429WithRetryAfter() throws Exception {
        doThrow(new TooManyRequestsException(30L, "Bạn đã tải lên quá nhiều ảnh bằng chứng."))
                .when(returnEvidenceRateLimiter).assertAllowed(any());

        mockMvc.perform(multipart("/api/v1/returns/evidence/upload")
                        .file(new MockMultipartFile("file", "evidence.jpg", "image/jpeg", JPEG_BYTES))
                        .with(jwt().jwt(j -> j.subject("fire-uid-1"))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "30"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        verifyNoInteractions(cloudinaryMediaService);
    }

    @Test
    void uploadEvidence_withoutToken_returns401() throws Exception {
        mockMvc.perform(multipart("/api/v1/returns/evidence/upload")
                        .file(new MockMultipartFile("file", "evidence.jpg", "image/jpeg", JPEG_BYTES)))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(cloudinaryMediaService, returnEvidenceRateLimiter);
    }

    @Test
    void adminUpdateStatus_asAdmin_returns200() throws Exception {
        ReturnRequestResponse approved = new ReturnRequestResponse(
                500L, 100L, "ORD-2026-0001", 5L, "Áo tweed greige", "M",
                ReturnRequestType.EXCHANGE_SIZE, "L", "Chật hơn dự kiến",
                "an@example.com", "0909123456", null, true, 4, ReturnRequestStatus.APPROVED, "Đã liên hệ khách",
                CREATED_AT, CREATED_AT);
        when(returnRequestService.updateStatus(eq(500L), any(UpdateReturnStatusRequest.class)))
                .thenReturn(approved);

        mockMvc.perform(patch("/api/v1/admin/returns/{id}/status", 500L)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\",\"adminNote\":\"Đã liên hệ khách\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.adminNote").value("Đã liên hệ khách"));
    }

    @Test
    void adminUpdateStatus_asStaff_returns403() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/returns/{id}/status", 500L)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_STAFF")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(returnRequestService);
    }
}
