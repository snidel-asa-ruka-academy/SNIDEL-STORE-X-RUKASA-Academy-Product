package com.snidel.store.aftersales.service;

import com.snidel.store.aftersales.domain.ReturnRequestStatus;
import com.snidel.store.aftersales.dto.request.CreateReturnRequest;
import com.snidel.store.aftersales.dto.request.UpdateReturnStatusRequest;
import com.snidel.store.aftersales.dto.response.ReturnRequestResponse;
import com.snidel.store.aftersales.entity.ReturnRequest;
import com.snidel.store.aftersales.repository.ReturnRequestRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.exception.AppException;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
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
    private final IdentityApi identityApi;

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
                .map(ReturnRequestService::toResponse)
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
                .map(ReturnRequestService::toResponse)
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
        returnRequest.setStatus(request.status());
        if (request.adminNote() != null) {
            returnRequest.setAdminNote(trimToNull(request.adminNote()));
        }
        return toResponse(returnRequestRepository.save(returnRequest));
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

    private static ReturnRequestResponse toResponse(ReturnRequest request) {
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
