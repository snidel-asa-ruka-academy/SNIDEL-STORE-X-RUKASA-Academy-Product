package com.snidel.store.lookbook.controller;

import com.snidel.store.lookbook.dto.request.CreateLookbookRequest;
import com.snidel.store.lookbook.dto.response.LookbookResponse;
import com.snidel.store.lookbook.service.UserLookbookService;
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

import java.util.List;

@RestController
@RequestMapping("/api/v1/lookbooks")
@RequiredArgsConstructor
public class LookbookController {

    private final UserLookbookService lookbookService;

    @GetMapping("/me")
    public List<LookbookResponse> listMine(@AuthenticationPrincipal Jwt jwt) {
        return lookbookService.getMine(jwt.getSubject());
    }

    @GetMapping("/{shareSlug}")
    public LookbookResponse getShared(@PathVariable String shareSlug) {
        return lookbookService.getByShareSlug(shareSlug);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LookbookResponse create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateLookbookRequest request
    ) {
        return lookbookService.create(jwt.getSubject(), request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long id
    ) {
        lookbookService.delete(jwt.getSubject(), id);
    }
}
