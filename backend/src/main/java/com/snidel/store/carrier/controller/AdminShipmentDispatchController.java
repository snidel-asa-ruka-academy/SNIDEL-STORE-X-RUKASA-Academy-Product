package com.snidel.store.carrier.controller;

import com.snidel.store.carrier.dto.DispatchShipmentResponse;
import com.snidel.store.carrier.service.CarrierDispatchService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/orders")
@RequiredArgsConstructor
public class AdminShipmentDispatchController {

    private final CarrierDispatchService carrierDispatchService;

    @PostMapping("/{code}/shipments/dispatch")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF', 'CSKH')")
    public DispatchShipmentResponse dispatch(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String code
    ) {
        return carrierDispatchService.dispatchOrder(jwt != null ? jwt.getSubject() : null, code);
    }
}
