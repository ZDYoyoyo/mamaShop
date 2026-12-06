package com.mamashop.product.dto;

import com.mamashop.product.entity.ProductImage;

/** 後台的商品圖片：要有 id 才能刪除、調整順序。 */
public record ProductImageResponse(Long id, String url) {

    public static ProductImageResponse from(ProductImage image) {
        return new ProductImageResponse(image.getId(), ProductImages.toUrl(image.getImagePath()));
    }
}
