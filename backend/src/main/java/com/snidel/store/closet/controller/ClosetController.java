package com.snidel.store.closet.controller;

import com.snidel.store.closet.dto.request.CreateClosetItemRequest;
import com.snidel.store.closet.dto.response.ClosetItemResponse;
import com.snidel.store.closet.dto.response.ClosetMatchResponse;
import com.snidel.store.closet.dto.response.ClosetOverviewResponse;
import com.snidel.store.closet.service.ClosetService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/closet")
@RequiredArgsConstructor
public class ClosetController {

    private final ClosetService closetService;

    @GetMapping
    public ClosetOverviewResponse getOverview(@AuthenticationPrincipal Jwt jwt) {
        return closetService.getOverview(jwt.getSubject());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClosetItemResponse addCustomItem(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateClosetItemRequest request
    ) {
        return closetService.addCustomItem(jwt.getSubject(), request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCustomItem(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id
    ) {
        closetService.deleteCustomItem(jwt.getSubject(), id);
    }

    @GetMapping("/matches/{productSlug}")
    public ClosetMatchResponse findMatches(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String productSlug
    ) {
        return closetService.findMatches(jwt.getSubject(), productSlug);
    }
}
