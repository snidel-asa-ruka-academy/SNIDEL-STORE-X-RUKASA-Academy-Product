package com.snidel.store.review.controller;

import com.snidel.store.review.dto.response.SizeTwinResponse;
import com.snidel.store.review.service.SizeTwinService;
import com.snidel.store.shared.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products/{slug}/size-twin")
@RequiredArgsConstructor
public class SizeTwinController {

    private static final int MIN_HEIGHT_CM = 135;
    private static final int MAX_HEIGHT_CM = 195;
    private static final int MIN_WEIGHT_KG = 35;
    private static final int MAX_WEIGHT_KG = 110;

    private final SizeTwinService sizeTwinService;

    @GetMapping
    public SizeTwinResponse getSizeTwin(
            @PathVariable String slug,
            @RequestParam int heightCm,
            @RequestParam int weightKg
    ) {
        if (heightCm < MIN_HEIGHT_CM || heightCm > MAX_HEIGHT_CM) {
            throw new BadRequestException(
                    "INVALID_HEIGHT",
                    "Chiều cao phải nằm trong khoảng 135-195 cm.",
                    "heightCm"
            );
        }
        if (weightKg < MIN_WEIGHT_KG || weightKg > MAX_WEIGHT_KG) {
            throw new BadRequestException(
                    "INVALID_WEIGHT",
                    "Cân nặng phải nằm trong khoảng 35-110 kg.",
                    "weightKg"
            );
        }
        return sizeTwinService.getSizeTwin(slug, heightCm, weightKg);
    }
}
