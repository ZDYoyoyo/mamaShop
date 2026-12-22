package com.mamashop.logistics.dto;

import com.mamashop.logistics.dto.HomeParcel.PackageSize;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 後台「建立物流單並出貨」。
 *
 * @param version         畫面上的訂單版本號（和其他後台操作一樣，比對不符回 409）
 * @param note            備註（寫進狀態紀錄）
 * @param packageSize     宅配才需要：包裹尺寸；沒填當作 60 cm
 * @param receiverZipCode 宅配才需要：收件人郵遞區號（3、5 或 6 碼數字）
 */
public record CreateShipmentRequest(
        @NotNull Long version,
        @Size(max = 255) String note,
        PackageSize packageSize,
        @Pattern(regexp = "^\\d{3}(\\d{2,3})?$", message = "郵遞區號需為 3、5 或 6 碼數字") String receiverZipCode) {

    public HomeParcel homeParcel() {
        return new HomeParcel(packageSize == null ? PackageSize.SIZE_60 : packageSize, receiverZipCode);
    }
}
