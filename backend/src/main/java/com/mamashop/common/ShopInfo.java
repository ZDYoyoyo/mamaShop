package com.mamashop.common;

/**
 * 商店對顧客顯示的名稱（後端用到的地方：通知信、綠界付款頁的交易說明、物流單的商品名稱）。
 *
 * <p>前端的店名在 {@code frontend/src/config/shop.js}，改名時兩邊一起改。
 * 專案、套件、資料庫的名稱（mamaShop／mamashop）是程式內部用的，顧客看不到，不用跟著改。
 */
public final class ShopInfo {

    /** 店名。綠界物流的商品名稱不能有特殊符號（例如 ^ ' ` ! @ # % & * + \ " < > | _ [ ]），改名時注意 */
    public static final String NAME = "達玲幸福手作";

    private ShopInfo() {
    }
}
