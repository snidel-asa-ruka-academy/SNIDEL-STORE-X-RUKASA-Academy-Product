package com.snidel.store.inventory.controller;

import com.snidel.store.inventory.dto.request.CreateReservationRequest;
import com.snidel.store.inventory.dto.response.ReservationResponse;
import com.snidel.store.inventory.dto.response.ReservationStatusResponse;
import com.snidel.store.inventory.service.InventoryReservationService;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reservations")
@RequiredArgsConstructor
public class ReservationController {

    private final InventoryReservationService reservationService;
    private final GuestOrderRateLimiter guestOrderRateLimiter;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationResponse createReservation(
            @Valid @RequestBody CreateReservationRequest request,
            HttpServletRequest httpRequest
    ) {
        guestOrderRateLimiter.assertAllowed(clientIp(httpRequest));
        return reservationService.createReservation(request);
    }

    @GetMapping("/{token}")
    public ReservationStatusResponse getReservation(@PathVariable String token) {
        return reservationService.getReservation(token);
    }

    @DeleteMapping("/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void releaseReservation(@PathVariable String token) {
        reservationService.releaseReservation(token);
    }

    private static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
