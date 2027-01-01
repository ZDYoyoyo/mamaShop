package com.mamashop.traffic.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 後台來源統計（GET /api/admin/traffic）。
 *
 * @param from    期間第一天（台灣日期）
 * @param to      期間最後一天（今天）
 * @param total   期間內的造訪次數
 * @param sources 各來源的次數，多的在前
 * @param daily   每天的次數，新的在前；沒有造訪的日子也列出來（0）
 */
public record TrafficResponse(LocalDate from, LocalDate to, long total, List<SourceCount> sources, List<Day> daily) {

    /** 一天的總次數與各來源的次數 */
    public record Day(LocalDate date, long visits, List<SourceCount> sources) {
    }
}
