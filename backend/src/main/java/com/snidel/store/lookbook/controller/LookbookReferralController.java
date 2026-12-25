package com.snidel.store.lookbook.controller;

import com.snidel.store.lookbook.dto.request.RecordLookbookReferralRequest;
import com.snidel.store.lookbook.dto.response.LookbookReferralResponse;
import com.snidel.store.lookbook.service.LookbookReferralService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/lookbooks/referrals")
@RequiredArgsConstructor
public class LookbookReferralController {

    private final LookbookReferralService referralService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LookbookReferralResponse record(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RecordLookbookReferralRequest request
    ) {
        return referralService.record(jwt.getSubject(), request);
    }

    @GetMapping("/me")
    public List<LookbookReferralResponse> listMine(@AuthenticationPrincipal Jwt jwt) {
        return referralService.getMine(jwt.getSubject());
    }
}
