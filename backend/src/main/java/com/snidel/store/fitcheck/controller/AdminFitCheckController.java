package com.snidel.store.fitcheck.controller;

import com.snidel.store.fitcheck.dto.response.AdminFitCheckRoomResponse;
import com.snidel.store.fitcheck.service.FitCheckService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/fit-check")
@PreAuthorize("hasAnyRole('ADMIN', 'CSKH', 'MERCHANDISER')")
@RequiredArgsConstructor
public class AdminFitCheckController {

    private final FitCheckService fitCheckService;

    @GetMapping
    public List<AdminFitCheckRoomResponse> listRooms() {
        return fitCheckService.listAdminRooms();
    }
}
