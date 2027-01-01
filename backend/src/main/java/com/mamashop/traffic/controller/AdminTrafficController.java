package com.mamashop.traffic.controller;

import com.mamashop.common.config.OpenApiConfig;
import com.mamashop.common.response.ApiResponse;
import com.mamashop.traffic.dto.TrafficResponse;
import com.mamashop.traffic.service.TrafficService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 後台來源統計。路徑在 /api/admin/** 底下，SecurityConfig 已限定 ADMIN */
@Tag(name = "後台：來源統計", description = "限管理員")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Validated
@RestController
@RequestMapping("/api/admin/traffic")
public class AdminTrafficController {

    private final TrafficService trafficService;

    public AdminTrafficController(TrafficService trafficService) {
        this.trafficService = trafficService;
    }

    @Operation(summary = "最近 N 天（含今天）各來源的造訪次數與每天的次數")
    @GetMapping
    public ApiResponse<TrafficResponse> get(
            @RequestParam(defaultValue = "30") @Min(1) @Max(TrafficService.MAX_DAYS) int days) {
        return ApiResponse.ok(trafficService.summary(days));
    }
}
