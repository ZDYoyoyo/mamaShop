package com.mamashop.common.logging;

/**
 * 把「外部送進來的值」寫進 log 前先整理：
 * <ul>
 *   <li>換行等控制字元換成 _：不然攻擊者送一個含換行的參數，就能在 log 裡偽造一整行假紀錄（log injection）</li>
 *   <li>截斷到 64 字：避免超長參數把 log 灌爆</li>
 * </ul>
 * 只用在訂單編號、交易編號、代碼這類「不是個資」的欄位。姓名、電話、地址這類個資根本不要寫進 log。
 */
public final class LogValues {

    private static final int MAX_LENGTH = 64;

    private LogValues() {
    }

    public static String safe(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.replaceAll("\\p{Cntrl}", "_");
        return cleaned.length() > MAX_LENGTH ? cleaned.substring(0, MAX_LENGTH) + "…" : cleaned;
    }
}
