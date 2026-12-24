package com.snidel.store.admin.service;

import com.snidel.store.admin.dto.response.AdminCustomerResponse;
import com.snidel.store.identity.domain.UserRole;
import com.snidel.store.identity.entity.User;
import com.snidel.store.identity.repository.UserRepository;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.payment.api.PaymentStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminCustomerService {

    private static final Set<OrderStatus> EXCLUDED_ORDER_STATUSES = EnumSet.of(
            OrderStatus.CANCELLED,
            OrderStatus.REJECTED,
            OrderStatus.DELIVERY_FAILED
    );

    private final UserRepository userRepository;
    private final OrderRepository orderRepository;

    @Transactional(readOnly = true)
    public List<AdminCustomerResponse> listCustomers(String search) {
        String searchPattern = normalizeSearch(search);
        List<User> customers = userRepository.findCustomers(UserRole.CUSTOMER, searchPattern);
        if (customers.isEmpty()) {
            return List.of();
        }

        List<Long> customerIds = customers.stream().map(User::getId).toList();
        Map<Long, List<Order>> ordersByUserId = orderRepository.findByUserIdIn(customerIds).stream()
                .filter(order -> order.getUserId() != null)
                .collect(Collectors.groupingBy(Order::getUserId));

        return customers.stream()
                .map(user -> toResponse(user, ordersByUserId.getOrDefault(user.getId(), List.of())))
                .toList();
    }

    private static String normalizeSearch(String search) {
        if (search == null || search.isBlank()) {
            return null;
        }
        return "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
    }

    private static AdminCustomerResponse toResponse(User user, List<Order> orders) {
        long totalOrders = 0;
        BigDecimal totalSpent = BigDecimal.ZERO;
        Instant lastOrderAt = null;

        for (Order order : orders) {
            if (!isCountedOrder(order)) {
                continue;
            }
            totalOrders++;
            if (order.getTotalAmount() != null) {
                totalSpent = totalSpent.add(order.getTotalAmount());
            }
            if (order.getCreatedAt() != null
                    && (lastOrderAt == null || order.getCreatedAt().isAfter(lastOrderAt))) {
                lastOrderAt = order.getCreatedAt();
            }
        }

        return new AdminCustomerResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                user.getStatus(),
                totalOrders,
                totalSpent,
                lastOrderAt,
                user.getCreatedAt()
        );
    }

    static boolean isCountedOrder(Order order) {
        if (order.getStatus() != null && EXCLUDED_ORDER_STATUSES.contains(order.getStatus())) {
            return false;
        }
        return order.getStatus() == OrderStatus.COMPLETED
                || order.getPaymentStatus() == PaymentStatus.PAID;
    }
}
