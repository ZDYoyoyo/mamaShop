package com.mamashop.common.exception;

import org.springframework.http.HttpStatus;

/**
 * 錯誤代碼：每個代碼對應一個 HTTP 狀態碼與預設訊息。
 * 各模組的業務錯誤（例如庫存不足、訂單狀態不允許）在實作該功能的任務再新增。
 */
public enum ErrorCode {

    // ===== 通用 =====
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "輸入資料有誤"),
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "請求格式錯誤"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "請先登入"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "沒有權限執行此操作"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "找不到資料"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "不支援此請求方法"),
    CONFLICT(HttpStatus.CONFLICT, "資料已被其他人修改，請重新整理後再試"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "系統發生錯誤，請稍後再試"),

    // ===== 會員 =====
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "此 Email 已經註冊過"),
    // 不區分「帳號不存在」和「密碼錯誤」，避免被拿來試探哪些 Email 有註冊
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Email 或密碼錯誤"),
    TOO_MANY_LOGIN_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "登入失敗次數過多，請稍後再試"),
    CANNOT_DISABLE_SELF(HttpStatus.CONFLICT, "不能停用自己的帳號"),

    // ===== 檔案上傳 =====
    INVALID_IMAGE(HttpStatus.BAD_REQUEST, "只接受 JPG、PNG、WebP 格式的圖片"),
    FILE_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "檔案超過大小上限（10MB）"),
    TOO_MANY_PRODUCT_IMAGES(HttpStatus.CONFLICT, "每個商品最多 8 張圖片，請先刪除不要的圖片"),

    // ===== 分類 =====
    CATEGORY_NAME_EXISTS(HttpStatus.CONFLICT, "分類名稱已存在"),
    CATEGORY_HAS_PRODUCTS(HttpStatus.CONFLICT, "分類底下還有商品（包含下架的），請先把商品改到其他分類"),

    // ===== 商品 =====
    STOCK_ADJUSTMENT_INVALID(HttpStatus.CONFLICT, "調整後庫存不可小於 0"),

    // ===== 運送方式 =====
    LAST_SHIPPING_METHOD(HttpStatus.CONFLICT, "至少要保留一種啟用中的運送方式"),

    // ===== 訂單 =====
    PRODUCT_UNAVAILABLE(HttpStatus.CONFLICT, "商品已下架或不存在"),
    INSUFFICIENT_STOCK(HttpStatus.CONFLICT, "商品庫存不足"),
    SHIPPING_METHOD_UNAVAILABLE(HttpStatus.CONFLICT, "此運送方式目前無法使用"),
    ORDER_AMOUNT_TOO_LARGE(HttpStatus.BAD_REQUEST, "訂單金額超過上限"),
    INVALID_ORDER_STATUS(HttpStatus.CONFLICT, "訂單目前的狀態不允許此操作"),
    ORDER_CANNOT_CANCEL(HttpStatus.CONFLICT, "訂單已確認，無法自行取消，請聯絡賣家"),
    // 防重複下單（R02）
    ORDER_TOKEN_REQUIRED(HttpStatus.BAD_REQUEST, "缺少結帳識別碼，請重新整理結帳頁"),
    ORDER_TOKEN_INVALID(HttpStatus.CONFLICT, "結帳頁已過期，請再按一次「確認下單」"),
    TOO_MANY_OPEN_ORDERS(HttpStatus.CONFLICT, "您還有未處理的訂單，請等賣家確認或取消後再下單"),
    ORDER_IN_PROGRESS(HttpStatus.CONFLICT, "訂單正在處理中，請稍候到「我的訂單」確認，不要重複送出"),

    // 線上付款（P01）
    PAYMENT_METHOD_UNAVAILABLE(HttpStatus.CONFLICT, "目前無法使用線上付款，請改用貨到付款"),
    COD_UNAVAILABLE(HttpStatus.CONFLICT, "目前不提供貨到付款，請改用線上付款"),
    ONLINE_PAYMENT_AMOUNT_INVALID(HttpStatus.BAD_REQUEST, "訂單金額有小數，無法線上付款，請改用貨到付款"),
    PAYMENT_NOT_ALLOWED(HttpStatus.CONFLICT, "這筆訂單目前不需要付款"),
    PAYMENT_EXPIRED(HttpStatus.CONFLICT, "已超過付款期限，訂單即將自動取消，請重新下單"),
    PAYMENT_TOO_MANY_ATTEMPTS(HttpStatus.CONFLICT, "付款嘗試次數過多，請聯絡賣家"),
    REFUND_NOT_ALLOWED(HttpStatus.CONFLICT, "只有「已取消或已退回、而且已付款」的訂單可以標記已退款"),

    // 物流（P02）
    CVS_MAP_UNAVAILABLE(HttpStatus.CONFLICT, "目前無法使用超商電子地圖，請手動填寫門市"),
    CVS_BRAND_UNAVAILABLE(HttpStatus.CONFLICT, "OK 超商店到店已停止服務，請選擇其他超商"),
    SHIPMENT_UNAVAILABLE(HttpStatus.CONFLICT, "還沒設定綠界物流（金鑰或寄件人），請手動填寫物流單號出貨"),
    SHIPMENT_NOT_ALLOWED(HttpStatus.CONFLICT, "只有「備貨中」的訂單可以建立物流單"),
    SHIPMENT_AMOUNT_INVALID(HttpStatus.CONFLICT, "綠界物流的金額需為 1～20,000 元的整數，請改用手動出貨"),
    HOME_SHIPMENT_UNAVAILABLE(HttpStatus.CONFLICT, "還沒設定黑貓宅配的寄件地址，請手動填寫物流單號出貨"),
    HOME_SHIPMENT_ADDRESS_INVALID(HttpStatus.CONFLICT, "收件地址需為 7～60 字的完整地址，請和顧客確認後改用手動出貨"),
    SHIPMENT_CREATE_FAILED(HttpStatus.BAD_GATEWAY, "綠界建立物流單失敗"),
    SHIPMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "這筆訂單還沒有物流單");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getDefaultMessage() {
        return defaultMessage;
    }
}
