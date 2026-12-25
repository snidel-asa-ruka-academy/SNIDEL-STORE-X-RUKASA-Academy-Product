package com.snidel.store.admin.controller;

import com.snidel.store.admin.dto.response.AdminCustomerResponse;
import com.snidel.store.admin.service.AdminCustomerService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/customers")
@PreAuthorize("hasAnyRole('ADMIN', 'CSKH')")
@RequiredArgsConstructor
public class AdminCustomerController {

    private final AdminCustomerService adminCustomerService;

    @GetMapping
    public List<AdminCustomerResponse> listCustomers(
            @RequestParam(required = false) String search
    ) {
        return adminCustomerService.listCustomers(search);
    }
}
