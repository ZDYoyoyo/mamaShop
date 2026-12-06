package com.mamashop.product.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;

/**
 * 商品的一張圖片。sortOrder 由小到大排列，第 1 張是封面（同步到 products.image_path）。
 *
 * <p>只存 productId，不做 @ManyToOne／Product 那邊也不做 @OneToMany：
 * 圖片一律透過 ProductImageRepository 依商品查詢、在 AdminProductImageService 裡增刪，
 * 不需要雙向關聯，也避免載入商品時不小心觸發 lazy loading 把圖片一起查出來。
 */
@Entity
@Table(name = "product_images")
public class ProductImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;

    @Column(name = "image_path", nullable = false, updatable = false)
    private String imagePath;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ProductImage() {
    }

    public ProductImage(Long productId, String imagePath, int sortOrder) {
        this.productId = productId;
        this.imagePath = imagePath;
        this.sortOrder = sortOrder;
    }

    public Long getId() {
        return id;
    }

    public Long getProductId() {
        return productId;
    }

    public String getImagePath() {
        return imagePath;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }
}
