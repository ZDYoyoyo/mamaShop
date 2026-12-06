package com.mamashop.product.service;

import static com.mamashop.product.repository.ProductSpecifications.hasStatus;
import static com.mamashop.product.repository.ProductSpecifications.inCategory;
import static com.mamashop.product.repository.ProductSpecifications.nameContains;

import com.mamashop.category.entity.Category;
import com.mamashop.category.repository.CategoryRepository;
import com.mamashop.common.exception.BusinessException;
import com.mamashop.common.exception.ErrorCode;
import com.mamashop.common.exception.NotFoundException;
import com.mamashop.common.response.PageResponse;
import com.mamashop.product.cache.ProductCacheEvictor;
import com.mamashop.product.dto.AdminProductResponse;
import com.mamashop.product.dto.ProductCreateRequest;
import com.mamashop.product.dto.ProductUpdateRequest;
import com.mamashop.product.entity.Product;
import com.mamashop.product.entity.ProductStatus;
import com.mamashop.product.repository.ProductImageRepository;
import com.mamashop.product.repository.ProductRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** 後台商品管理：看得到所有狀態的商品。前台查詢在 {@link ProductService}。 */
@Service
public class AdminProductService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductImageRepository productImageRepository;
    private final ProductCacheEvictor productCacheEvictor;

    public AdminProductService(ProductRepository productRepository, CategoryRepository categoryRepository,
                               ProductImageRepository productImageRepository, ProductCacheEvictor productCacheEvictor) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.productImageRepository = productImageRepository;
        this.productCacheEvictor = productCacheEvictor;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminProductResponse> search(Long categoryId, String keyword, ProductStatus status,
                                                     int page, int size) {
        Specification<Product> spec = Specification.unrestricted();
        if (status != null) {
            spec = spec.and(hasStatus(status));
        }
        if (categoryId != null) {
            spec = spec.and(inCategory(categoryId));
        }
        if (StringUtils.hasText(keyword)) {
            spec = spec.and(nameContains(keyword.trim()));
        }
        return PageResponse.of(
                productRepository.findAll(spec, PageRequest.of(page - 1, size, NEWEST_FIRST)),
                AdminProductResponse::from);
    }

    @Transactional(readOnly = true)
    public AdminProductResponse get(Long id) {
        return withImages(findOrThrow(id));
    }

    @Transactional
    public AdminProductResponse create(ProductCreateRequest request) {
        Product product = new Product();
        product.setCategory(findCategory(request.categoryId()));
        product.setName(request.name());
        product.setDescription(request.description());
        product.setPrice(request.price());
        product.setStock(request.stock());
        product.setStatus(request.status() == null ? ProductStatus.OFF_SALE : request.status());
        Product saved = productRepository.saveAndFlush(product);
        // 新增時直接上架的話，前台列表要出現它（下架的新商品清了也無妨）
        productCacheEvictor.evictProduct(saved.getId());
        return AdminProductResponse.from(saved, List.of()); // 新商品還沒有圖片
    }

    @Transactional
    public AdminProductResponse update(Long id, ProductUpdateRequest request) {
        Product product = findOrThrow(id);
        product.setCategory(findCategory(request.categoryId()));
        product.setName(request.name());
        product.setDescription(request.description());
        product.setPrice(request.price());
        // 改價格不影響已成立的訂單：訂單明細存的是下單當下的價格快照
        productCacheEvictor.evictProduct(id);
        return withImages(productRepository.saveAndFlush(product));
    }

    @Transactional
    public AdminProductResponse changeStatus(Long id, ProductStatus status) {
        Product product = findOrThrow(id);
        product.setStatus(status);
        productCacheEvictor.evictProduct(id);
        return withImages(productRepository.saveAndFlush(product));
    }

    @Transactional
    public AdminProductResponse adjustStock(Long id, int delta) {
        int updated = productRepository.adjustStock(id, delta, Instant.now());
        if (updated == 0) {
            // 0 筆：商品不存在，或調整後會小於 0
            findOrThrow(id);
            throw new BusinessException(ErrorCode.STOCK_ADJUSTMENT_INVALID);
        }
        productCacheEvictor.evictProduct(id);
        // adjustStock 執行後會清掉一級快取（clearAutomatically），這裡重新查詢拿到最新庫存
        return withImages(findOrThrow(id));
    }

    /** 單一商品的回應附上全部圖片（編輯頁要顯示）；列表不附，見 AdminProductResponse.from(Product) */
    private AdminProductResponse withImages(Product product) {
        return AdminProductResponse.from(product,
                productImageRepository.findByProductIdOrderBySortOrderAscIdAsc(product.getId()));
    }

    private Product findOrThrow(Long id) {
        return productRepository.findWithCategoryById(id).orElseThrow(() -> new NotFoundException("找不到商品"));
    }

    private Category findCategory(Long categoryId) {
        return categoryRepository.findById(categoryId).orElseThrow(() -> new NotFoundException("找不到分類"));
    }
}
