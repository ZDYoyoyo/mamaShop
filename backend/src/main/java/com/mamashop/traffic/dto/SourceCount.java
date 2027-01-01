package com.mamashop.traffic.dto;

/** 一個來源在期間內的造訪次數 */
public record SourceCount(String source, long visits) {
}
