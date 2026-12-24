package com.snidel.store.wishlist.controller;

import com.snidel.store.wishlist.dto.response.WishlistItemResponse;
import com.snidel.store.wishlist.service.WishlistService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/wishlist")
@RequiredArgsConstructor
public class WishlistController {

    private final WishlistService wishlistService;

    @GetMapping
    public List<WishlistItemResponse> listWishlist(@AuthenticationPrincipal Jwt jwt) {
        return wishlistService.listWishlist(jwt.getSubject());
    }

    @PostMapping("/{productId}")
    public WishlistItemResponse addToWishlist(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long productId
    ) {
        return wishlistService.addToWishlist(jwt.getSubject(), productId);
    }

    @DeleteMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeFromWishlist(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long productId
    ) {
        wishlistService.removeFromWishlist(jwt.getSubject(), productId);
    }
}
