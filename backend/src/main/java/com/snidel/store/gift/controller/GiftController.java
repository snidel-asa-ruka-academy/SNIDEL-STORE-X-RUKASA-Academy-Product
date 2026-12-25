package com.snidel.store.gift.controller;

import com.snidel.store.gift.dto.request.ClaimGiftRequest;
import com.snidel.store.gift.dto.request.CreateGiftRequest;
import com.snidel.store.gift.dto.response.GiftCardResponse;
import com.snidel.store.gift.dto.response.GiftCreatedResponse;
import com.snidel.store.gift.service.GiftService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/gifts")
@RequiredArgsConstructor
public class GiftController {

    private final GiftService giftService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GiftCreatedResponse createGift(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateGiftRequest request
    ) {
        return giftService.createGift(jwt.getSubject(), request);
    }

    @GetMapping("/me")
    public List<GiftCreatedResponse> listMyGifts(@AuthenticationPrincipal Jwt jwt) {
        return giftService.getMyGifts(jwt.getSubject());
    }

    @GetMapping("/{token}")
    public GiftCardResponse getGiftCard(@PathVariable String token) {
        return giftService.getGiftCard(token);
    }

    @PostMapping("/{token}/claim")
    public GiftCardResponse claimGift(
            @PathVariable String token,
            @Valid @RequestBody ClaimGiftRequest request
    ) {
        return giftService.claimGift(token, request);
    }
}
