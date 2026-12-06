package com.mamashop.shop.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 商店的經營者資訊（隱私權政策、購物須知頁顯示），從環境變數讀取。
 *
 * <p>為什麼不寫在前端程式裡：repo 是公開的，負責人姓名、電話、Email 寫進原始碼就會永久留在 GitHub 的歷史紀錄。
 * 放在主機的 deploy/.env，網站照樣顯示，但原始碼裡看不到。
 *
 * <p>沒設定時都是空字串，前端會顯示「暫定版本」的提醒（展示站、本機開發）。
 *
 * @param operator     負責人或商號名稱
 * @param contactEmail 客服 Email
 * @param phone        客服電話
 * @param address      聯絡地址（可以只寫到縣市）
 * @param serviceHours 客服時間
 */
@ConfigurationProperties(prefix = "app.shop")
public record ShopProperties(String operator, String contactEmail, String phone, String address, String serviceHours) {

    public ShopProperties {
        operator = trim(operator);
        contactEmail = trim(contactEmail);
        phone = trim(phone);
        address = trim(address);
        serviceHours = trim(serviceHours);
    }

    /** 經營者、Email、電話、地址都有填（客服時間可以不填） */
    public boolean complete() {
        return !operator.isEmpty() && !contactEmail.isEmpty() && !phone.isEmpty() && !address.isEmpty();
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
