package com.mamashop.shop.controller;

import com.mamashop.common.response.ApiResponse;
import com.mamashop.shop.config.ShopProperties;
import com.mamashop.shop.dto.ShopInfoResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 商店資訊：隱私權政策、購物須知頁顯示的經營者與聯絡方式（不用登入） */
@Tag(name = "商店資訊")
@RestController
public class ShopController {

    private final ShopProperties shopProperties;

    public ShopController(ShopProperties shopProperties) {
        this.shopProperties = shopProperties;
    }

    @Operation(summary = "商店資訊")
    @GetMapping("/api/shop-info")
    public ApiResponse<ShopInfoResponse> info() {
        return ApiResponse.ok(ShopInfoResponse.from(shopProperties));
    }
}
