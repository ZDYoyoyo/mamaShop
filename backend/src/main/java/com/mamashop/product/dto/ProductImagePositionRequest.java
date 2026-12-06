package com.mamashop.product.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 把圖片移到第幾個位置（從 0 開始，0 = 封面）。
 * 「設為封面」送 0；「前移／後移」送目前位置 -1／+1。超過最後一張就放到最後。
 */
public record ProductImagePositionRequest(@NotNull @Min(0) @Max(100) Integer position) {
}
