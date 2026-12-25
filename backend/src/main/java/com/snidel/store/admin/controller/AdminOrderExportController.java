package com.snidel.store.admin.controller;

import com.snidel.store.admin.service.OrderCsvExportService;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.payment.api.PaymentStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/orders")
@PreAuthorize("hasAnyRole('ADMIN', 'CSKH')")
@RequiredArgsConstructor
public class AdminOrderExportController {

    private static final MediaType CSV_UTF8 = MediaType.parseMediaType("text/csv; charset=UTF-8");

    private final OrderCsvExportService orderCsvExportService;

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportOrders(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) PaymentStatus paymentStatus
    ) {
        byte[] csv = orderCsvExportService.exportOrdersCsv(status, paymentStatus);
        return ResponseEntity.ok()
                .contentType(CSV_UTF8)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"snidel-orders.csv\"")
                .body(csv);
    }
}
