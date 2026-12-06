package com.mamashop.product.dto;

import com.mamashop.product.entity.Product;
import com.mamashop.product.entity.ProductImage;
import java.math.BigDecimal;
import java.util.List;

/** 商品詳情：呼叫前 category 必須已載入（Repository 用 @EntityGraph 一起查出來）。 */
public record ProductDetailResponse(
        Long id,
        String name,
        String description,
        BigDecimal price,
        int stock,
        String imageUrl,
        Long categoryId,
        String categoryName,
        List<String> imageUrls) {

    /**
     * Redis 裡可能還有加這個欄位之前快取的舊資料（TTL 10 分鐘），讀回來 imageUrls 是 null：
     * 用封面補成一張，前端不用另外處理。
     */
    public ProductDetailResponse {
        if (imageUrls == null) {
            imageUrls = imageUrl == null ? List.of() : List.of(imageUrl);
        }
    }

    /** images：依顯示順序，第 1 張和 imageUrl（封面）相同 */
    public static ProductDetailResponse from(Product product, List<ProductImage> images) {
        return new ProductDetailResponse(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                product.getStock(),
                ProductImages.toUrl(product.getImagePath()),
                product.getCategory().getId(),
                product.getCategory().getName(),
                images.stream().map(image -> ProductImages.toUrl(image.getImagePath())).toList());
    }
}
