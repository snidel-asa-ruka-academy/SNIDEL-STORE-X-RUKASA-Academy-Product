package com.snidel.store.fitcheck.controller;

import com.snidel.store.fitcheck.dto.request.CastFitCheckVoteRequest;
import com.snidel.store.fitcheck.dto.request.CreateFitCheckRoomRequest;
import com.snidel.store.fitcheck.dto.response.FitCheckRoomResponse;
import com.snidel.store.fitcheck.service.FitCheckService;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/fit-check")
@RequiredArgsConstructor
public class FitCheckController {

    private final FitCheckService fitCheckService;
    private final GuestOrderRateLimiter rateLimiter;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FitCheckRoomResponse createRoom(
            @Valid @RequestBody CreateFitCheckRoomRequest request,
            HttpServletRequest httpRequest
    ) {
        rateLimiter.assertAllowed(clientIp(httpRequest));
        return fitCheckService.createRoom(request);
    }

    @GetMapping("/{roomCode}")
    public FitCheckRoomResponse getRoom(@PathVariable String roomCode) {
        return fitCheckService.getRoom(roomCode);
    }

    @PostMapping("/{roomCode}/votes")
    public FitCheckRoomResponse castVote(
            @PathVariable String roomCode,
            @Valid @RequestBody CastFitCheckVoteRequest request,
            HttpServletRequest httpRequest
    ) {
        rateLimiter.assertAllowed(clientIp(httpRequest));
        return fitCheckService.castVote(roomCode, request);
    }

    private static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
