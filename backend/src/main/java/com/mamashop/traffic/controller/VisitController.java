package com.mamashop.traffic.controller;

import com.mamashop.traffic.dto.RecordVisitRequest;
import com.mamashop.traffic.service.TrafficService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 前台記錄造訪來源（不用登入，SecurityConfig 開放）。回 204，沒有內容 */
@Tag(name = "來源統計")
@RestController
public class VisitController {

    private final TrafficService trafficService;

    public VisitController(TrafficService trafficService) {
        this.trafficService = trafficService;
    }

    @Operation(summary = "記錄一次造訪的來源（連結標記 ?from= 或來源網站）")
    @PostMapping("/api/visits")
    public ResponseEntity<Void> record(@Valid @RequestBody RecordVisitRequest request, HttpServletRequest http) {
        // 從自己網站過來（例如站內連結另開分頁）算 direct：用請求的主機名稱判斷（Nginx 會帶 Host）
        trafficService.record(request.from(), request.referrer(), http.getServerName());
        return ResponseEntity.noContent().build();
    }
}
