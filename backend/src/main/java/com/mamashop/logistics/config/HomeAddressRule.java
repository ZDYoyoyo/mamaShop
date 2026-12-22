package com.mamashop.logistics.config;

/**
 * 黑貓宅配的地址規則（綠界「產生物流訂單」的 SenderAddress／ReceiverAddress）：
 * 超過 6 個字、最多 60 個字。太短的地址（例如只寫「台北市」）綠界會拒絕建單。
 */
public final class HomeAddressRule {

    public static final int MIN_LENGTH = 7;
    public static final int MAX_LENGTH = 60;

    private HomeAddressRule() {
    }

    public static boolean isValid(String address) {
        if (address == null) {
            return false;
        }
        int length = address.strip().codePointCount(0, address.strip().length());
        return length >= MIN_LENGTH && length <= MAX_LENGTH;
    }
}
