package com.mamashop.product.repository;

import com.mamashop.product.entity.ProductImage;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {

    /** 依顯示順序（第 1 張是封面）；sortOrder 相同時用 id 決定，結果才固定 */
    List<ProductImage> findByProductIdOrderBySortOrderAscIdAsc(Long productId);
}
