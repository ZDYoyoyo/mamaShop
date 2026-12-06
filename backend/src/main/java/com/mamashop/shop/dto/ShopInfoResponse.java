package com.mamashop.shop.dto;

import com.mamashop.common.ShopInfo;
import com.mamashop.shop.config.ShopProperties;

/**
 * 商店資訊（公開）。
 *
 * @param complete 經營者資料是否都填好了；false 時前端顯示「暫定版本」的提醒
 */
public record ShopInfoResponse(String name, String operator, String contactEmail, String phone,
                               String address, String serviceHours, boolean complete) {

    public static ShopInfoResponse from(ShopProperties p) {
        return new ShopInfoResponse(ShopInfo.NAME, p.operator(), p.contactEmail(), p.phone(),
                p.address(), p.serviceHours(), p.complete());
    }
}
