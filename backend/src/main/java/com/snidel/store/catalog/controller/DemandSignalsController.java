package com.snidel.store.catalog.controller;

import com.snidel.store.catalog.dto.response.DemandSignalsResponse;
import com.snidel.store.catalog.service.DemandSignalsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class DemandSignalsController {

    private final DemandSignalsService demandSignalsService;

    @GetMapping("/{slug}/demand-signals")
    public DemandSignalsResponse getDemandSignals(@PathVariable String slug) {
        return demandSignalsService.getDemandSignals(slug);
    }
}
