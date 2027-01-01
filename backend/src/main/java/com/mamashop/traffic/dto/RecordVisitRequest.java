package com.mamashop.traffic.dto;

import jakarta.validation.constraints.Size;

/**
 * 前台記錄一次造訪（POST /api/visits）。
 *
 * @param from     網址上的連結標記 ?from=（例如 threads），沒有就是 null
 * @param referrer 瀏覽器的 document.referrer（從哪個網站點過來），沒有就是 null；只用來判斷來源，不儲存
 */
public record RecordVisitRequest(@Size(max = 100) String from, @Size(max = 500) String referrer) {
}
