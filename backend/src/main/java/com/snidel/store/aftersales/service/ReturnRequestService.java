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
import com.snidel.store.loyalty.api.LoyaltyApi;
import com.snidel.store.loyalty.entity.StoreCreditTransaction;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.exception.AppException;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class ReturnRequestService {

    private static final Map<ReturnRequestStatus, Set<ReturnRequestStatus>> ALLOWED_TRANSITIONS =
            new EnumMap<>(ReturnRequestStatus.class);

    static {
        ALLOWED_TRANSITIONS.put(ReturnRequestStatus.PENDING,
                EnumSet.of(ReturnRequestStatus.APPROVED, ReturnRequestStatus.REJECTED));
        ALLOWED_TRANSITIONS.put(ReturnRequestStatus.APPROVED,
                EnumSet.of(ReturnRequestStatus.COMPLETED));
        ALLOWED_TRANSITIONS.put(ReturnRequestStatus.REJECTED,
                EnumSet.noneOf(ReturnRequestStatus.class));
        ALLOWED_TRANSITIONS.put(ReturnRequestStatus.COMPLETED,
                EnumSet.noneOf(ReturnRequestStatus.class));
    }

    private final ReturnRequestRepository returnRequestRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ProductVariantRepository productVariantRepository;
    private final IdentityApi identityApi;
    private final CatalogApi catalogApi;
    private final LoyaltyApi loyaltyApi;

    @Autowired
    public ReturnRequestService(
            ReturnRequestRepository returnRequestRepository,
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            ProductVariantRepository productVariantRepository,
            IdentityApi identityApi,
            CatalogApi catalogApi,
            LoyaltyApi loyaltyApi
    ) {
        this.returnRequestRepository = returnRequestRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.productVariantRepository = productVariantRepository;
        this.identityApi = identityApi;
        this.catalogApi = catalogApi;
        this.loyaltyApi = loyaltyApi;
    }

    public ReturnRequestService(
            ReturnRequestRepository returnRequestRepository,
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            ProductVariantRepository productVariantRepository,
            IdentityApi identityApi,
            CatalogApi catalogApi
    ) {
        this(returnRequestRepository, orderRepository, orderItemRepository,
                productVariantRepository, identityApi, catalogApi, null);
    }

    // ---------------------------------------------------------------------
    // Customer / guest operations
    // ---------------------------------------------------------------------

    @Transactional
    public ReturnRequestResponse createReturn(CreateReturnRequest request, String firebaseUid) {
        if (request == null
                || isBlank(request.orderCode())
                || request.requestedType() == null
                || isBlank(request.reason())) {
            throw new BadRequestException(
                    "INVALID_RETURN_REQUEST", "Dữ liệu yêu cầu đổi trả không hợp lệ.", "requestedType");
        }
        String evidenceImageUrl = trimToNull(request.evidenceImageUrl());
        if (evidenceImageUrl != null && !evidenceImageUrl.startsWith("https://")) {
            throw new BadRequestException(
                    "INVALID_EVIDENCE_URL",
                    "Link ảnh bằng chứng phải bắt đầu bằng https://.",
                    "evidenceImageUrl");
        }

        Order order = orderRepository.findByOrderCode(request.orderCode().trim())
                .orElseThrow(ReturnRequestService::orderNotFound);
        AuthenticatedUser user = resolveUser(firebaseUid);
        boolean owner = isOwner(order, user);
        boolean contactMatch = contactMatches(order, request.contactEmail(), request.contactPhone());
        if (!owner && !contactMatch) {
            throw orderNotFound();
        }

        String productName = trimToNull(request.productName());
        String currentSize = trimToNull(request.currentSize());
        if (request.orderItemId() != null) {
            OrderItem item = orderItemRepository.findById(request.orderItemId())
                    .filter(candidate -> order.getId().equals(candidate.getOrderId()))
                    .orElseThrow(() -> new BadRequestException(
                            "ORDER_ITEM_NOT_FOUND",
                            "Không tìm thấy sản phẩm này trong đơn hàng.",
                            "orderItemId"));
            if (productName == null) {
                productName = trimToNull(item.getProductNameSnapshot());
            }
            if (currentSize == null) {
                currentSize = trimToNull(item.getSizeSnapshot());
            }
        }
        if (productName == null) {
            throw new BadRequestException(
                    "PRODUCT_NAME_REQUIRED", "Tên sản phẩm không được để trống.", "productName");
        }

        ReturnRequest entity = ReturnRequest.builder()
                .orderId(order.getId())
                .orderCode(order.getOrderCode())
                .orderItemId(request.orderItemId())
                .productName(productName)
                .currentSize(currentSize)
                .requestedType(request.requestedType())
                .requestedSize(trimToNull(request.requestedSize()))
                .reason(request.reason().trim())
                .contactEmail(trimToNull(request.contactEmail()))
                .contactPhone(trimToNull(request.contactPhone()))
                .evidenceImageUrl(evidenceImageUrl)
                .build();
        return toResponse(returnRequestRepository.save(entity));
    }

    @Transactional(readOnly = true)
    public List<ReturnRequestResponse> listReturnsForOrder(
            String orderCode,
            String contactEmail,
            String contactPhone,
            String firebaseUid
    ) {
        if (isBlank(orderCode)) {
            throw new BadRequestException("ORDER_CODE_REQUIRED", "Mã đơn hàng không được để trống.", "orderCode");
        }
        Order order = orderRepository.findByOrderCode(orderCode.trim())
                .orElseThrow(ReturnRequestService::orderNotFound);
        AuthenticatedUser user = resolveUser(firebaseUid);
        boolean owner = isOwner(order, user);
        boolean contactMatch = contactMatches(order, contactEmail, contactPhone);
        if (!owner && !contactMatch) {
            throw orderNotFound();
        }
        return returnRequestRepository.findByOrderIdOrderByCreatedAtDescIdDesc(order.getId())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    // ---------------------------------------------------------------------
    // Admin operations
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<ReturnRequestResponse> listAdminReturns(ReturnRequestStatus statusFilter) {
        List<ReturnRequest> requests = statusFilter == null
                ? returnRequestRepository.findAllByOrderByCreatedAtDescIdDesc()
                : returnRequestRepository.findByStatusOrderByCreatedAtDescIdDesc(statusFilter);
        return requests.stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public ReturnRequestResponse updateStatus(Long id, UpdateReturnStatusRequest request) {
        if (request == null || request.status() == null) {
            throw new BadRequestException(
                    "INVALID_RETURN_STATUS", "Trạng thái yêu cầu không được để trống.", "status");
        }
        ReturnRequest returnRequest = returnRequestRepository.findById(id)
                .orElseThrow(() -> new NotFoundException(
                        "RETURN_REQUEST_NOT_FOUND", "Không tìm thấy yêu cầu đổi trả."));
        validateTransition(returnRequest.getStatus(), request.status());
        ReturnRequestStatus previousStatus = returnRequest.getStatus();
        returnRequest.setStatus(request.status());
        if (request.adminNote() != null) {
            returnRequest.setAdminNote(trimToNull(request.adminNote()));
        }
        if (previousStatus == ReturnRequestStatus.APPROVED
                && request.status() == ReturnRequestStatus.COMPLETED) {
            applyCompletionEffects(returnRequest, request);
        }
        return toResponse(returnRequestRepository.save(returnRequest));
    }

    private void applyCompletionEffects(ReturnRequest returnRequest, UpdateReturnStatusRequest request) {
        String refundReference = trimToNull(request.refundReference());
        if (refundReference != null) {
            returnRequest.setAdminNote(appendRefundReference(returnRequest.getAdminNote(), refundReference));
        }
        if (returnRequest.getRequestedType() == ReturnRequestType.EXCHANGE_SIZE) {
            completeExchangeSize(returnRequest, request);
        } else if (returnRequest.getRequestedType() == ReturnRequestType.RETURN_REFUND
                || returnRequest.getRequestedType() == ReturnRequestType.DEFECT_REPORT) {
            completeRestock(returnRequest, request);
            completeStoreCreditRefund(returnRequest, request);
        }
    }

    private void completeStoreCreditRefund(ReturnRequest returnRequest, UpdateReturnStatusRequest request) {
        if (!"STORE_CREDIT".equalsIgnoreCase(trimToNull(request.refundMode())) || loyaltyApi == null) {
            return;
        }
        Order order = orderRepository.findById(returnRequest.getOrderId()).orElse(null);
        if (order == null || order.getUserId() == null) {
            throw new BadRequestException(
                    "STORE_CREDIT_REQUIRES_MEMBER",
                    "Chỉ hỗ trợ hoàn tiền vào ví Store Credit cho đơn hàng của thành viên đã đăng nhập.",
                    "refundMode"
            );
        }
        BigDecimal refundAmount = request.refundAmount();
        if (refundAmount == null || refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            OrderItem item = resolveOrderItem(returnRequest);
            refundAmount = item != null
                    ? calculateProratedRefundAmount(order, item)
                    : nonNegativeAmount(order.getTotalAmount());
        }
        if (refundAmount == null || refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        String refCode = "RET-" + returnRequest.getId();
        loyaltyApi.creditStoreCredit(
                order.getUserId(),
                refundAmount,
                StoreCreditTransaction.TYPE_RETURN_REFUND,
                refCode,
                null,
                "Hoàn tiền đổi/trả đơn " + order.getOrderCode() + " (" + refundAmount.toPlainString() + "₫) vào ví Store Credit."
        );
        returnRequest.setAdminNote(appendRefundReference(returnRequest.getAdminNote(), "STORE_CREDIT " + refCode));
    }

    /**
     * Prorates any order-level voucher discount across a single returned line item so partial
     * returns never refund more than the customer actually paid for that item.
     */
    static BigDecimal calculateProratedRefundAmount(Order order, OrderItem item) {
        BigDecimal lineTotal = nonNegativeAmount(item.getLineTotal());
        BigDecimal subtotal = nonNegativeAmount(order.getSubtotal());
        BigDecimal storeCreditUsed = nonNegativeAmount(order.getStoreCreditUsed());
        BigDecimal voucherDiscount = nonNegativeAmount(order.getDiscountAmount())
                .subtract(storeCreditUsed)
                .max(BigDecimal.ZERO);

        BigDecimal proratedDiscount = BigDecimal.ZERO;
        if (voucherDiscount.compareTo(BigDecimal.ZERO) > 0 && subtotal.compareTo(BigDecimal.ZERO) > 0) {
            proratedDiscount = voucherDiscount
                    .multiply(lineTotal)
                    .divide(subtotal, 0, RoundingMode.HALF_UP)
                    .min(lineTotal);
        }
        BigDecimal netItemRefund = lineTotal.subtract(proratedDiscount).max(BigDecimal.ZERO);

        BigDecimal orderNetPaid = nonNegativeAmount(order.getTotalAmount())
                .add(storeCreditUsed)
                .subtract(nonNegativeAmount(order.getShippingFee()))
                .max(BigDecimal.ZERO);
        if (orderNetPaid.compareTo(BigDecimal.ZERO) > 0) {
            netItemRefund = netItemRefund.min(orderNetPaid);
        }
        return netItemRefund;
    }

    private static BigDecimal nonNegativeAmount(BigDecimal amount) {
        return amount == null || amount.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : amount;
    }

    private void completeRestock(ReturnRequest returnRequest, UpdateReturnStatusRequest request) {
        if (Boolean.FALSE.equals(request.restockReturnedItem())) {
            return;
        }
        OrderItem item = resolveOrderItem(returnRequest);
        if (item == null || item.getVariantId() == null) {
            return;
        }
        catalogApi.increaseStock(item.getVariantId(), 1);
    }

    private void completeExchangeSize(ReturnRequest returnRequest, UpdateReturnStatusRequest request) {
        if (Boolean.FALSE.equals(request.processExchangeSwap())) {
            return;
        }
        String requestedSize = trimToNull(returnRequest.getRequestedSize());
        if (requestedSize == null) {
            return;
        }
        OrderItem item = resolveOrderItem(returnRequest);
        if (item == null || item.getProductId() == null) {
            return;
        }
        ProductVariant targetVariant = productVariantRepository
                .findByProductIdAndStatusOrderByIdAsc(item.getProductId(), CatalogStatus.ACTIVE)
                .stream()
                .filter(variant -> variant.getSize() != null
                        && variant.getSize().trim().equalsIgnoreCase(requestedSize))
                .filter(variant -> variant.getStock() >= 1)
                .findFirst()
                .orElseThrow(() -> new ConflictException(
                        "EXCHANGE_SIZE_OUT_OF_STOCK", "Size muốn đổi hiện không đủ tồn kho."));
        catalogApi.decreaseStockOrThrow(targetVariant.getId(), 1);
        if (!Boolean.FALSE.equals(request.restockReturnedItem()) && item.getVariantId() != null) {
            catalogApi.increaseStock(item.getVariantId(), 1);
        }
    }

    private OrderItem resolveOrderItem(ReturnRequest returnRequest) {
        if (returnRequest.getOrderItemId() == null) {
            return null;
        }
        return orderItemRepository.findById(returnRequest.getOrderItemId()).orElse(null);
    }

    private static String appendRefundReference(String existingNote, String refundReference) {
        String suffix = "Mã hoàn tiền: " + refundReference;
        String base = trimToNull(existingNote);
        String combined;
        if (base == null) {
            combined = suffix;
        } else {
            String separator = " | ";
            int maxBaseLength = 500 - separator.length() - suffix.length();
            if (maxBaseLength > 0) {
                String trimmedBase = base.length() > maxBaseLength
                        ? base.substring(0, maxBaseLength)
                        : base;
                combined = trimmedBase + separator + suffix;
            } else {
                combined = suffix;
            }
        }
        return combined.length() > 500 ? combined.substring(0, 500) : combined;
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private AuthenticatedUser resolveUser(String firebaseUid) {
        if (isBlank(firebaseUid)) {
            return null;
        }
        try {
            return identityApi.requireActiveUser(firebaseUid);
        } catch (AppException ex) {
            // Optional identity on a permitAll endpoint: fall back to contact verification.
            return null;
        }
    }

    private static boolean isOwner(Order order, AuthenticatedUser user) {
        return user != null
                && order.getUserId() != null
                && order.getUserId().equals(user.id());
    }

    private static boolean contactMatches(Order order, String contactEmail, String contactPhone) {
        String email = trimToNull(contactEmail);
        String phone = trimToNull(contactPhone);
        boolean emailMatches = email != null
                && order.getGuestEmail() != null
                && order.getGuestEmail().trim().toLowerCase(Locale.ROOT)
                .equals(email.toLowerCase(Locale.ROOT));
        boolean phoneMatches = phone != null
                && order.getGuestPhone() != null
                && order.getGuestPhone().trim().equalsIgnoreCase(phone);
        return emailMatches || phoneMatches;
    }

    private static void validateTransition(ReturnRequestStatus current, ReturnRequestStatus target) {
        if (current == target) {
            throw new ConflictException(
                    "INVALID_RETURN_STATUS_TRANSITION",
                    "Yêu cầu đổi trả đã ở trạng thái " + target + ".");
        }
        Set<ReturnRequestStatus> allowed = ALLOWED_TRANSITIONS.getOrDefault(
                current, EnumSet.noneOf(ReturnRequestStatus.class));
        if (!allowed.contains(target)) {
            throw new ConflictException(
                    "INVALID_RETURN_STATUS_TRANSITION",
                    "Không thể chuyển trạng thái yêu cầu đổi trả từ " + current + " sang " + target + ".");
        }
    }

    private static NotFoundException orderNotFound() {
        return new NotFoundException(
                "ORDER_NOT_FOUND",
                "Không tìm thấy đơn hàng khớp với thông tin tra cứu.");
    }

    private ReturnRequestResponse toResponse(ReturnRequest request) {
        Boolean requestedSizeInStock = null;
        Integer requestedSizeStockCount = null;
        if (request.getRequestedType() == ReturnRequestType.EXCHANGE_SIZE
                && request.getOrderItemId() != null
                && !isBlank(request.getRequestedSize())) {
            Long productId = orderItemRepository.findById(request.getOrderItemId())
                    .map(OrderItem::getProductId)
                    .orElse(null);
            if (productId != null) {
                int stock = productVariantRepository
                        .findByProductIdAndSizeAndStatus(
                                productId, request.getRequestedSize(), CatalogStatus.ACTIVE)
                        .stream()
                        .mapToInt(ProductVariant::getStock)
                        .sum();
                requestedSizeStockCount = stock;
                requestedSizeInStock = stock > 0;
            }
        }
        return new ReturnRequestResponse(
                request.getId(),
                request.getOrderId(),
                request.getOrderCode(),
                request.getOrderItemId(),
                request.getProductName(),
                request.getCurrentSize(),
                request.getRequestedType(),
                request.getRequestedSize(),
                request.getReason(),
                request.getContactEmail(),
                request.getContactPhone(),
                request.getEvidenceImageUrl(),
                requestedSizeInStock,
                requestedSizeStockCount,
                request.getStatus(),
                request.getAdminNote(),
                request.getCreatedAt(),
                request.getUpdatedAt()
        );
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
