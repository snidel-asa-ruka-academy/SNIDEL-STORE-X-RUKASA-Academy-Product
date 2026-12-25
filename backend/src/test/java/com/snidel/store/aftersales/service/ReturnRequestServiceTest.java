package com.snidel.store.aftersales.service;

import com.snidel.store.aftersales.domain.ReturnRequestStatus;
import com.snidel.store.aftersales.domain.ReturnRequestType;
import com.snidel.store.aftersales.dto.request.CreateReturnRequest;
import com.snidel.store.aftersales.dto.request.UpdateReturnStatusRequest;
import com.snidel.store.aftersales.dto.response.ReturnRequestResponse;
import com.snidel.store.aftersales.entity.ReturnRequest;
import com.snidel.store.aftersales.repository.ReturnRequestRepository;
import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReturnRequestServiceTest {

    private static final String ORDER_CODE = "ORD-2026-0001";

    @Mock
    private ReturnRequestRepository returnRequestRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private ProductVariantRepository productVariantRepository;
    @Mock
    private IdentityApi identityApi;
    @Mock
    private CatalogApi catalogApi;

    @InjectMocks
    private ReturnRequestService service;

    private static Order guestOrder() {
        Order order = Order.builder()
                .orderCode(ORDER_CODE)
                .guestEmail("an@example.com")
                .guestPhone("0909123456")
                .totalAmount(new BigDecimal("1000000"))
                .recipientName("Nguyen An")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("HCM")
                .build();
        order.setId(100L);
        return order;
    }

    private static Order memberOrder(long userId) {
        Order order = Order.builder()
                .orderCode(ORDER_CODE)
                .userId(userId)
                .totalAmount(new BigDecimal("1000000"))
                .recipientName("Nguyen An")
                .recipientPhone("0909123456")
                .shippingAddressSnapshot("HCM")
                .build();
        order.setId(100L);
        return order;
    }

    private static OrderItem item(long id, long orderId) {
        OrderItem item = OrderItem.builder()
                .orderId(orderId)
                .productId(11L)
                .variantId(101L)
                .productNameSnapshot("Áo tweed greige")
                .skuSnapshot("SKU-1")
                .colorSnapshot("Greige")
                .sizeSnapshot("M")
                .unitPrice(new BigDecimal("1000000"))
                .quantity(1)
                .lineTotal(new BigDecimal("1000000"))
                .build();
        item.setId(id);
        return item;
    }

    private static CreateReturnRequest guestRequest(String email, String phone) {
        return new CreateReturnRequest(
                " " + ORDER_CODE + " ",
                null,
                "Áo tweed greige",
                "M",
                ReturnRequestType.EXCHANGE_SIZE,
                "L",
                "Chật hơn dự kiến",
                email,
                phone,
                null
        );
    }

    private static ProductVariant variant(long productId, String size, int stock) {
        return ProductVariant.builder()
                .productId(productId)
                .sku("SKU-" + productId + "-" + size + "-" + stock)
                .colorName("Greige")
                .size(size)
                .price(new BigDecimal("1000000"))
                .stock(stock)
                .status(CatalogStatus.ACTIVE)
                .build();
    }

    private static ProductVariant variantWithId(long id, long productId, String size, int stock) {
        ProductVariant variant = variant(productId, size, stock);
        variant.setId(id);
        return variant;
    }

    private static ReturnRequest completionEntity(
            ReturnRequestType type,
            String requestedSize,
            Long orderItemId,
            String adminNote
    ) {
        ReturnRequest entity = ReturnRequest.builder()
                .orderId(100L)
                .orderCode(ORDER_CODE)
                .orderItemId(orderItemId)
                .productName("Áo tweed greige")
                .currentSize("M")
                .requestedType(type)
                .requestedSize(requestedSize)
                .reason("Lý do đổi trả")
                .status(ReturnRequestStatus.APPROVED)
                .adminNote(adminNote)
                .build();
        entity.setId(500L);
        return entity;
    }

    private static ReturnRequest savedEntity(ReturnRequestStatus status) {
        ReturnRequest entity = ReturnRequest.builder()
                .orderId(100L)
                .orderCode(ORDER_CODE)
                .productName("Áo tweed greige")
                .currentSize("M")
                .requestedType(ReturnRequestType.EXCHANGE_SIZE)
                .requestedSize("L")
                .reason("Chật hơn dự kiến")
                .status(status)
                .build();
        entity.setId(500L);
        return entity;
    }

    private void stubSave() {
        when(returnRequestRepository.save(any(ReturnRequest.class))).thenAnswer(inv -> {
            ReturnRequest entity = inv.getArgument(0);
            if (entity.getId() == null) {
                entity.setId(500L);
            }
            return entity;
        });
    }

    @Test
    void createReturn_guestWithMatchingEmail_createsPending() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));
        stubSave();

        ReturnRequestResponse res = service.createReturn(guestRequest("  AN@Example.com ", null), null);

        assertThat(res.orderId()).isEqualTo(100L);
        assertThat(res.orderCode()).isEqualTo(ORDER_CODE);
        assertThat(res.status()).isEqualTo(ReturnRequestStatus.PENDING);
        assertThat(res.requestedType()).isEqualTo(ReturnRequestType.EXCHANGE_SIZE);
        assertThat(res.requestedSize()).isEqualTo("L");
        assertThat(res.reason()).isEqualTo("Chật hơn dự kiến");
        verify(identityApi, never()).requireActiveUser(any());
    }

    @Test
    void createReturn_guestWithMatchingPhone_createsPending() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));
        stubSave();

        ReturnRequestResponse res = service.createReturn(guestRequest(null, " 0909123456 "), null);

        assertThat(res.status()).isEqualTo(ReturnRequestStatus.PENDING);
        assertThat(res.contactPhone()).isEqualTo("0909123456");
    }

    @Test
    void createReturn_wrongContact_throwsNotFoundWithoutSaving() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));

        assertThatThrownBy(() -> service.createReturn(guestRequest("other@example.com", "0999999999"), null))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("Không tìm thấy đơn hàng");

        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    void createReturn_noContactAndNoOwner_throwsNotFound() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));

        assertThatThrownBy(() -> service.createReturn(guestRequest(null, null), null))
                .isInstanceOf(NotFoundException.class);
        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    void createReturn_unknownOrder_throwsNotFound() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createReturn(guestRequest("an@example.com", null), null))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void createReturn_memberOwner_createsPendingWithoutContact() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(memberOrder(7L)));
        when(identityApi.requireActiveUser("fire-uid-1"))
                .thenReturn(new AuthenticatedUser(7L, "fire-uid-1", "an@example.com", "Nguyen An", "CUSTOMER", false));
        stubSave();

        ReturnRequestResponse res = service.createReturn(guestRequest(null, null), "fire-uid-1");

        assertThat(res.status()).isEqualTo(ReturnRequestStatus.PENDING);
        verify(returnRequestRepository).save(any(ReturnRequest.class));
    }

    @Test
    void createReturn_memberOtherUser_throwsNotFound() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(memberOrder(7L)));
        when(identityApi.requireActiveUser("fire-uid-2"))
                .thenReturn(new AuthenticatedUser(8L, "fire-uid-2", "other@example.com", "Other", "CUSTOMER", false));

        assertThatThrownBy(() -> service.createReturn(guestRequest(null, null), "fire-uid-2"))
                .isInstanceOf(NotFoundException.class);
        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    void createReturn_orderItemFromAnotherOrder_throwsBadRequest() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));
        when(orderItemRepository.findById(5L)).thenReturn(Optional.of(item(5L, 999L)));

        CreateReturnRequest request = new CreateReturnRequest(
                ORDER_CODE, 5L, null, null, ReturnRequestType.RETURN_REFUND, null,
                "Không vừa", "an@example.com", null, null);

        assertThatThrownBy(() -> service.createReturn(request, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Không tìm thấy sản phẩm");
        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    void createReturn_orderItemFillsProductNameAndCurrentSize() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));
        when(orderItemRepository.findById(5L)).thenReturn(Optional.of(item(5L, 100L)));
        stubSave();

        CreateReturnRequest request = new CreateReturnRequest(
                ORDER_CODE, 5L, null, null, ReturnRequestType.DEFECT_REPORT, null,
                "Đường may bị lỗi", "an@example.com", null, null);

        ReturnRequestResponse res = service.createReturn(request, null);

        assertThat(res.orderItemId()).isEqualTo(5L);
        assertThat(res.productName()).isEqualTo("Áo tweed greige");
        assertThat(res.currentSize()).isEqualTo("M");
        assertThat(res.requestedType()).isEqualTo(ReturnRequestType.DEFECT_REPORT);
    }

    @Test
    void createReturn_missingProductNameWithoutOrderItem_throwsBadRequest() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));

        CreateReturnRequest request = new CreateReturnRequest(
                ORDER_CODE, null, "  ", null, ReturnRequestType.RETURN_REFUND, null,
                "Không vừa", "an@example.com", null, null);

        assertThatThrownBy(() -> service.createReturn(request, null))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void createReturn_httpsEvidenceUrl_isTrimmedAndPersisted() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));
        stubSave();

        CreateReturnRequest request = new CreateReturnRequest(
                ORDER_CODE, null, "Áo tweed greige", "M", ReturnRequestType.EXCHANGE_SIZE, "L",
                "Chật hơn dự kiến", "an@example.com", null,
                "  https://cdn.example.com/evidence/photo.jpg  ");

        ReturnRequestResponse res = service.createReturn(request, null);

        assertThat(res.evidenceImageUrl()).isEqualTo("https://cdn.example.com/evidence/photo.jpg");
    }

    @Test
    void createReturn_blankEvidenceUrl_isIgnored() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));
        stubSave();

        CreateReturnRequest request = new CreateReturnRequest(
                ORDER_CODE, null, "Áo tweed greige", "M", ReturnRequestType.EXCHANGE_SIZE, "L",
                "Chật hơn dự kiến", "an@example.com", null, "   ");

        ReturnRequestResponse res = service.createReturn(request, null);

        assertThat(res.evidenceImageUrl()).isNull();
    }

    @Test
    void createReturn_nonHttpsEvidenceUrl_throwsBadRequestWithInvalidEvidenceUrl() {
        CreateReturnRequest request = new CreateReturnRequest(
                ORDER_CODE, null, "Áo tweed greige", "M", ReturnRequestType.EXCHANGE_SIZE, "L",
                "Chật hơn dự kiến", "an@example.com", null, "http://cdn.example.com/evidence.jpg");

        assertThatThrownBy(() -> service.createReturn(request, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("https://")
                .extracting("code")
                .isEqualTo("INVALID_EVIDENCE_URL");
        verifyNoInteractions(orderRepository, returnRequestRepository);
    }

    @Test
    void createReturn_exchangeSizeWithStock_setsRequestedSizeInStockAndCount() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));
        when(orderItemRepository.findById(5L)).thenReturn(Optional.of(item(5L, 100L)));
        when(productVariantRepository.findByProductIdAndSizeAndStatus(11L, "L", CatalogStatus.ACTIVE))
                .thenReturn(List.of(variant(11L, "L", 2), variant(11L, "L", 3)));
        stubSave();

        CreateReturnRequest request = new CreateReturnRequest(
                ORDER_CODE, 5L, null, null, ReturnRequestType.EXCHANGE_SIZE, "L",
                "Chật hơn dự kiến", "an@example.com", null, null);

        ReturnRequestResponse res = service.createReturn(request, null);

        assertThat(res.requestedSizeInStock()).isTrue();
        assertThat(res.requestedSizeStockCount()).isEqualTo(5);
        verify(productVariantRepository).findByProductIdAndSizeAndStatus(11L, "L", CatalogStatus.ACTIVE);
    }

    @Test
    void createReturn_exchangeSizeOutOfStock_setsRequestedSizeInStockFalseAndZero() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));
        when(orderItemRepository.findById(5L)).thenReturn(Optional.of(item(5L, 100L)));
        when(productVariantRepository.findByProductIdAndSizeAndStatus(11L, "L", CatalogStatus.ACTIVE))
                .thenReturn(List.of());
        stubSave();

        CreateReturnRequest request = new CreateReturnRequest(
                ORDER_CODE, 5L, null, null, ReturnRequestType.EXCHANGE_SIZE, "L",
                "Chật hơn dự kiến", "an@example.com", null, null);

        ReturnRequestResponse res = service.createReturn(request, null);

        assertThat(res.requestedSizeInStock()).isFalse();
        assertThat(res.requestedSizeStockCount()).isZero();
    }

    @Test
    void createReturn_nonExchangeType_leavesStockFieldsNull() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));
        when(orderItemRepository.findById(5L)).thenReturn(Optional.of(item(5L, 100L)));
        stubSave();

        CreateReturnRequest request = new CreateReturnRequest(
                ORDER_CODE, 5L, null, null, ReturnRequestType.RETURN_REFUND, "L",
                "Không vừa", "an@example.com", null, null);

        ReturnRequestResponse res = service.createReturn(request, null);

        assertThat(res.requestedSizeInStock()).isNull();
        assertThat(res.requestedSizeStockCount()).isNull();
        verifyNoInteractions(productVariantRepository);
    }

    @Test
    void createReturn_exchangeSizeWithoutOrderItem_leavesStockFieldsNull() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));
        stubSave();

        ReturnRequestResponse res = service.createReturn(guestRequest("an@example.com", null), null);

        assertThat(res.requestedSizeInStock()).isNull();
        assertThat(res.requestedSizeStockCount()).isNull();
        verifyNoInteractions(productVariantRepository);
    }

    @Test
    void listReturnsForOrder_contactMismatch_throwsNotFound() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));

        assertThatThrownBy(() -> service.listReturnsForOrder(ORDER_CODE, "other@example.com", null, null))
                .isInstanceOf(NotFoundException.class);
        verifyNoInteractions(returnRequestRepository);
    }

    @Test
    void listReturnsForOrder_matchingContactEmail_returnsList() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(guestOrder()));
        when(returnRequestRepository.findByOrderIdOrderByCreatedAtDescIdDesc(100L))
                .thenReturn(List.of(savedEntity(ReturnRequestStatus.PENDING)));

        List<ReturnRequestResponse> result =
                service.listReturnsForOrder(ORDER_CODE, " AN@example.com ", null, null);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo(500L);
    }

    @Test
    void listReturnsForOrder_ownerJwt_returnsList() {
        when(orderRepository.findByOrderCode(ORDER_CODE)).thenReturn(Optional.of(memberOrder(7L)));
        when(identityApi.requireActiveUser("fire-uid-1"))
                .thenReturn(new AuthenticatedUser(7L, "fire-uid-1", "an@example.com", "Nguyen An", "CUSTOMER", false));
        when(returnRequestRepository.findByOrderIdOrderByCreatedAtDescIdDesc(100L))
                .thenReturn(List.of(savedEntity(ReturnRequestStatus.APPROVED)));

        List<ReturnRequestResponse> result = service.listReturnsForOrder(ORDER_CODE, null, null, "fire-uid-1");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).status()).isEqualTo(ReturnRequestStatus.APPROVED);
    }

    @Test
    void updateStatus_pendingToApproved_setsStatusAndAdminNote() {
        ReturnRequest entity = savedEntity(ReturnRequestStatus.PENDING);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));
        when(returnRequestRepository.save(entity)).thenReturn(entity);

        ReturnRequestResponse res = service.updateStatus(
                500L, new UpdateReturnStatusRequest(ReturnRequestStatus.APPROVED, "Đã liên hệ khách"));

        assertThat(res.status()).isEqualTo(ReturnRequestStatus.APPROVED);
        assertThat(res.adminNote()).isEqualTo("Đã liên hệ khách");
        verify(returnRequestRepository).save(entity);
    }

    @Test
    void updateStatus_pendingToRejected_works() {
        ReturnRequest entity = savedEntity(ReturnRequestStatus.PENDING);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));
        when(returnRequestRepository.save(entity)).thenReturn(entity);

        ReturnRequestResponse res = service.updateStatus(
                500L, new UpdateReturnStatusRequest(ReturnRequestStatus.REJECTED, "Quá thời hạn đổi trả"));

        assertThat(res.status()).isEqualTo(ReturnRequestStatus.REJECTED);
    }

    @Test
    void updateStatus_approvedToCompleted_works() {
        ReturnRequest entity = savedEntity(ReturnRequestStatus.APPROVED);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));
        when(returnRequestRepository.save(entity)).thenReturn(entity);

        ReturnRequestResponse res = service.updateStatus(
                500L, new UpdateReturnStatusRequest(ReturnRequestStatus.COMPLETED, null));

        assertThat(res.status()).isEqualTo(ReturnRequestStatus.COMPLETED);
    }

    @Test
    void updateStatus_returnRefundCompleted_restockTrue_increasesStock() {
        ReturnRequest entity = completionEntity(ReturnRequestType.RETURN_REFUND, null, 5L, null);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));
        when(orderItemRepository.findById(5L)).thenReturn(Optional.of(item(5L, 100L)));
        when(returnRequestRepository.save(entity)).thenReturn(entity);

        ReturnRequestResponse res = service.updateStatus(
                500L, new UpdateReturnStatusRequest(ReturnRequestStatus.COMPLETED, null, true, null, null));

        assertThat(res.status()).isEqualTo(ReturnRequestStatus.COMPLETED);
        verify(catalogApi).increaseStock(101L, 1);
        verify(catalogApi, never()).decreaseStockOrThrow(any(), anyInt());
    }

    @Test
    void updateStatus_returnRefundCompleted_restockFalse_skipsStockChange() {
        ReturnRequest entity = completionEntity(ReturnRequestType.RETURN_REFUND, null, 5L, null);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));
        when(returnRequestRepository.save(entity)).thenReturn(entity);

        ReturnRequestResponse res = service.updateStatus(
                500L, new UpdateReturnStatusRequest(ReturnRequestStatus.COMPLETED, null, false, null, null));

        assertThat(res.status()).isEqualTo(ReturnRequestStatus.COMPLETED);
        verifyNoInteractions(catalogApi);
    }

    @Test
    void updateStatus_defectReportCompleted_defaultRestock_increasesStock() {
        ReturnRequest entity = completionEntity(ReturnRequestType.DEFECT_REPORT, null, 5L, null);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));
        when(orderItemRepository.findById(5L)).thenReturn(Optional.of(item(5L, 100L)));
        when(returnRequestRepository.save(entity)).thenReturn(entity);

        service.updateStatus(500L, new UpdateReturnStatusRequest(ReturnRequestStatus.COMPLETED, null));

        verify(catalogApi).increaseStock(101L, 1);
    }

    @Test
    void updateStatus_exchangeSizeCompleted_swapsStock() {
        ReturnRequest entity = completionEntity(ReturnRequestType.EXCHANGE_SIZE, " l ", 5L, null);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));
        when(orderItemRepository.findById(5L)).thenReturn(Optional.of(item(5L, 100L)));
        when(productVariantRepository.findByProductIdAndStatusOrderByIdAsc(11L, CatalogStatus.ACTIVE))
                .thenReturn(List.of(
                        variantWithId(101L, 11L, "M", 3),
                        variantWithId(202L, 11L, "L", 2)));
        when(returnRequestRepository.save(entity)).thenReturn(entity);

        ReturnRequestResponse res = service.updateStatus(
                500L, new UpdateReturnStatusRequest(ReturnRequestStatus.COMPLETED, null, null, true, null));

        assertThat(res.status()).isEqualTo(ReturnRequestStatus.COMPLETED);
        InOrder order = inOrder(catalogApi);
        order.verify(catalogApi).decreaseStockOrThrow(202L, 1);
        order.verify(catalogApi).increaseStock(101L, 1);
    }

    @Test
    void updateStatus_exchangeSizeCompleted_targetOutOfStock_throwsConflict() {
        ReturnRequest entity = completionEntity(ReturnRequestType.EXCHANGE_SIZE, "L", 5L, null);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));
        when(orderItemRepository.findById(5L)).thenReturn(Optional.of(item(5L, 100L)));
        when(productVariantRepository.findByProductIdAndStatusOrderByIdAsc(11L, CatalogStatus.ACTIVE))
                .thenReturn(List.of(variantWithId(202L, 11L, "L", 0)));

        assertThatThrownBy(() -> service.updateStatus(
                500L, new UpdateReturnStatusRequest(ReturnRequestStatus.COMPLETED, null, null, true, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("không đủ tồn kho")
                .extracting("code")
                .isEqualTo("EXCHANGE_SIZE_OUT_OF_STOCK");
        verifyNoInteractions(catalogApi);
        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    void updateStatus_exchangeSizeCompleted_processExchangeSwapFalse_skipsSwap() {
        ReturnRequest entity = completionEntity(ReturnRequestType.EXCHANGE_SIZE, "L", 5L, null);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));
        when(returnRequestRepository.save(entity)).thenReturn(entity);

        ReturnRequestResponse res = service.updateStatus(
                500L, new UpdateReturnStatusRequest(ReturnRequestStatus.COMPLETED, null, null, false, null));

        assertThat(res.status()).isEqualTo(ReturnRequestStatus.COMPLETED);
        verifyNoInteractions(catalogApi);
    }

    @Test
    void updateStatus_completedWithRefundReference_appendsToAdminNote() {
        ReturnRequest entity = completionEntity(ReturnRequestType.RETURN_REFUND, null, null, "Đã hoàn tiền");
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));
        when(returnRequestRepository.save(entity)).thenReturn(entity);

        ReturnRequestResponse res = service.updateStatus(
                500L, new UpdateReturnStatusRequest(
                        ReturnRequestStatus.COMPLETED, null, null, null, "  REF-123  "));

        assertThat(res.adminNote()).isEqualTo("Đã hoàn tiền | Mã hoàn tiền: REF-123");
    }

    @Test
    void updateStatus_completedWithRefundReference_capsAdminNoteAt500Chars() {
        String longNote = "a".repeat(495);
        ReturnRequest entity = completionEntity(ReturnRequestType.RETURN_REFUND, null, null, longNote);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));
        when(returnRequestRepository.save(entity)).thenReturn(entity);

        ReturnRequestResponse res = service.updateStatus(
                500L, new UpdateReturnStatusRequest(
                        ReturnRequestStatus.COMPLETED, null, null, null, "REF-999"));

        assertThat(res.adminNote()).hasSize(500);
        assertThat(res.adminNote()).contains("Mã hoàn tiền: REF-999");
    }

    @Test
    void updateStatus_pendingToCompleted_throwsConflict() {
        ReturnRequest entity = savedEntity(ReturnRequestStatus.PENDING);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));

        assertThatThrownBy(() -> service.updateStatus(
                500L, new UpdateReturnStatusRequest(ReturnRequestStatus.COMPLETED, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Không thể chuyển trạng thái");
        verify(returnRequestRepository, never()).save(any());
    }

    @Test
    void updateStatus_sameStatus_throwsConflict() {
        ReturnRequest entity = savedEntity(ReturnRequestStatus.APPROVED);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));

        assertThatThrownBy(() -> service.updateStatus(
                500L, new UpdateReturnStatusRequest(ReturnRequestStatus.APPROVED, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("đã ở trạng thái");
    }

    @Test
    void updateStatus_rejectedToApproved_throwsConflict() {
        ReturnRequest entity = savedEntity(ReturnRequestStatus.REJECTED);
        when(returnRequestRepository.findById(500L)).thenReturn(Optional.of(entity));

        assertThatThrownBy(() -> service.updateStatus(
                500L, new UpdateReturnStatusRequest(ReturnRequestStatus.APPROVED, null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updateStatus_unknown_throwsNotFound() {
        when(returnRequestRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateStatus(
                404L, new UpdateReturnStatusRequest(ReturnRequestStatus.APPROVED, null)))
                .isInstanceOf(NotFoundException.class);
    }
}
