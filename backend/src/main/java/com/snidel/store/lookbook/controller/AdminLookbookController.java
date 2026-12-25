package com.snidel.store.lookbook.controller;

import com.snidel.store.lookbook.dto.request.UpdateLookbookVisibilityRequest;
import com.snidel.store.lookbook.dto.response.AdminLookbookResponse;
import com.snidel.store.lookbook.service.UserLookbookService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/lookbooks")
@PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
@RequiredArgsConstructor
public class AdminLookbookController {

    private final UserLookbookService lookbookService;

    @GetMapping
    public List<AdminLookbookResponse> listLookbooks() {
        return lookbookService.listAdminLookbooks();
    }

    @PatchMapping("/{id}/visibility")
    public AdminLookbookResponse updateVisibility(
            @PathVariable Long id,
            @Valid @RequestBody UpdateLookbookVisibilityRequest request
    ) {
        return lookbookService.updateLookbookVisibility(id, request.isPublic());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        lookbookService.adminDelete(id);
    }
}
