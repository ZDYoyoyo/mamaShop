package com.mamashop.product.dto;

import com.mamashop.product.entity.Product;
import com.mamashop.product.entity.ProductImage;
import com.mamashop.product.entity.ProductStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** 後台商品資料：比前台多了狀態、時間與圖片 id（刪除、排序用）。呼叫前 category 必須已載入（@EntityGraph）。 */
public record AdminProductResponse(
        Long id,
        Long categoryId,
        String categoryName,
        String name,
        String description,
        BigDecimal price,
        int stock,
        String imageUrl,
        ProductStatus status,
        Instant createdAt,
        Instant updatedAt,
        List<ProductImageResponse> images) {

    /** 列表用：不查圖片（每個商品多查一次就是 N+1），images 是 null，封面看 imageUrl */
    public static AdminProductResponse from(Product product) {
        return from(product, null);
    }

    /** 單一商品（編輯頁、各種修改後的回應）：附上全部圖片，依顯示順序 */
    public static AdminProductResponse from(Product product, List<ProductImage> images) {
        return new AdminProductResponse(
                product.getId(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                product.getStock(),
                ProductImages.toUrl(product.getImagePath()),
                product.getStatus(),
                product.getCreatedAt(),
                product.getUpdatedAt(),
                images == null ? null : images.stream().map(ProductImageResponse::from).toList());
    }
}
