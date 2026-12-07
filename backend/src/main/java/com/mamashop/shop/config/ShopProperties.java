package com.mamashop.shop.config;

import java.util.regex.Pattern;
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
 * @param lineUrl      LINE 官方帳號的加好友連結（https://lin.ee/… 或 https://line.me/…）；沒填就不顯示 LINE 按鈕
 */
@ConfigurationProperties(prefix = "app.shop")
public record ShopProperties(String operator, String contactEmail, String phone, String address, String serviceHours,
                             String lineUrl) {

    /**
     * 只接受 LINE 官方的網域。這個連結會做成按鈕給顧客點：打錯字或被改成別的網址（例如釣魚網站）時，
     * 寧可讓後端啟動失敗、馬上發現，也不要把顧客帶到別的地方。
     */
    private static final Pattern LINE_URL = Pattern.compile("^https://(lin\\.ee|line\\.me|page\\.line\\.me)/[^\\s\"'<>]+$");

    public ShopProperties {
        operator = trim(operator);
        contactEmail = trim(contactEmail);
        phone = trim(phone);
        address = trim(address);
        serviceHours = trim(serviceHours);
        lineUrl = trim(lineUrl);
        if (!lineUrl.isEmpty() && !LINE_URL.matcher(lineUrl).matches()) {
            throw new IllegalStateException("SHOP_LINE_URL 必須是 LINE 官方帳號的連結（https://lin.ee/… 或 https://line.me/…），目前是：" + lineUrl);
        }
    }

    /** 經營者、Email、電話、地址都有填（客服時間可以不填） */
    public boolean complete() {
        return !operator.isEmpty() && !contactEmail.isEmpty() && !phone.isEmpty() && !address.isEmpty();
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
