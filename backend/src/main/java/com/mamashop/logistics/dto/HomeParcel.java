package com.mamashop.logistics.dto;

/**
 * 黑貓宅配建單時，家人在後台填的包裹資料。
 *
 * @param size            包裹尺寸（長＋寬＋高），決定運費
 * @param receiverZipCode 收件人郵遞區號（綠界必填；訂單只有地址，所以由家人建單時填）
 */
public record HomeParcel(PackageSize size, String receiverZipCode) {

    /** 黑貓的包裹尺寸（綠界的 Specification）。目前只寄常溫，150 cm 也可以用 */
    public enum PackageSize {
        SIZE_60("0001"),
        SIZE_90("0002"),
        SIZE_120("0003"),
        SIZE_150("0004");

        private final String ecpayCode;

        PackageSize(String ecpayCode) {
            this.ecpayCode = ecpayCode;
        }

        public String ecpayCode() {
            return ecpayCode;
        }
    }
}
