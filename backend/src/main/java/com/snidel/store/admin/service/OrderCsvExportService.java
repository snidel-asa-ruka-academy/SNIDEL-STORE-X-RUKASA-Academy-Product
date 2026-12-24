package com.snidel.store.admin.service;

import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.payment.api.PaymentStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderCsvExportService {

    private static final String BOM = "\uFEFF";
    private static final String HEADER = String.join(",",
            "orderCode",
            "status",
            "paymentMethod",
            "paymentStatus",
            "totalAmount",
            "recipientName",
            "recipientPhone",
            "shippingAddress",
            "guestEmail",
            "guestPhone",
            "note",
            "voucherCode",
            "createdAt"
    );

    private final OrderRepository orderRepository;

    @Transactional(readOnly = true)
    public byte[] exportOrdersCsv(OrderStatus status, PaymentStatus paymentStatus) {
        List<Order> orders = orderRepository.findOrdersForExport(status, paymentStatus);
        StringBuilder csv = new StringBuilder(BOM).append(HEADER).append("\r\n");
        for (Order order : orders) {
            csv.append(toCsvRow(order)).append("\r\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String toCsvRow(Order order) {
        return String.join(",",
                escapeCsvCell(order.getOrderCode()),
                escapeCsvCell(order.getStatus() != null ? order.getStatus().name() : null),
                escapeCsvCell(order.getPaymentMethod() != null ? order.getPaymentMethod().name() : null),
                escapeCsvCell(order.getPaymentStatus() != null ? order.getPaymentStatus().name() : null),
                escapeCsvCell(order.getTotalAmount() != null ? order.getTotalAmount().toPlainString() : null),
                escapeCsvCell(order.getRecipientName()),
                escapeCsvCell(order.getRecipientPhone()),
                escapeCsvCell(order.getShippingAddressSnapshot()),
                escapeCsvCell(order.getGuestEmail()),
                escapeCsvCell(order.getGuestPhone()),
                escapeCsvCell(order.getNote()),
                escapeCsvCell(order.getVoucherCode()),
                escapeCsvCell(order.getCreatedAt() != null ? order.getCreatedAt().toString() : null)
        );
    }

    static String escapeCsvCell(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw;
        if (!value.isEmpty() && isFormulaTrigger(value.charAt(0))) {
            value = "'" + value;
        }
        if (value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0) {
            value = "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private static boolean isFormulaTrigger(char firstChar) {
        return firstChar == '='
                || firstChar == '+'
                || firstChar == '-'
                || firstChar == '@'
                || firstChar == '\t'
                || firstChar == '\r';
    }
}
