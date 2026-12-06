package com.mamashop.product.service;

import com.mamashop.common.exception.BusinessException;
import com.mamashop.common.exception.ErrorCode;
import com.mamashop.common.exception.NotFoundException;
import com.mamashop.common.storage.ImageStorageService;
import com.mamashop.product.cache.ProductCacheEvictor;
import com.mamashop.product.dto.AdminProductResponse;
import com.mamashop.product.entity.Product;
import com.mamashop.product.entity.ProductImage;
import com.mamashop.product.repository.ProductImageRepository;
import com.mamashop.product.repository.ProductRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * 後台管理商品的多張圖片：新增、刪除、調整順序。第 1 張是封面。
 *
 * <p>三個規則，每個操作都遵守：
 * <ol>
 *   <li><b>先鎖商品</b>（{@link ProductRepository#findByIdForUpdate}）：同一個商品的圖片操作排隊執行，
 *       「數張數再新增」「讀順序再改順序」不會被另一個請求插隊（和 OrderService 先鎖會員再數未處理訂單同一個道理）</li>
 *   <li><b>重新編號 0..n-1 並同步封面</b>：products.image_path 永遠等於第 1 張，商品列表、購物車只讀它</li>
 *   <li><b>檔案在交易結束後才動</b>：資料庫 commit 了才刪舊檔；rollback 就刪掉剛存的新檔。
 *       檔案系統不在資料庫交易裡，不能跟著 rollback</li>
 * </ol>
 */
@Service
public class AdminProductImageService {

    /** 每個商品最多幾張（改這裡也要改 ErrorCode.TOO_MANY_PRODUCT_IMAGES 的訊息、前端 MAX_IMAGES） */
    public static final int MAX_IMAGES = 8;
    private static final String IMAGE_SUB_DIR = "products";

    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final ImageStorageService imageStorageService;
    private final ProductCacheEvictor productCacheEvictor;

    public AdminProductImageService(ProductRepository productRepository,
                                    ProductImageRepository productImageRepository,
                                    ImageStorageService imageStorageService,
                                    ProductCacheEvictor productCacheEvictor) {
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.imageStorageService = imageStorageService;
        this.productCacheEvictor = productCacheEvictor;
    }

    /** 新增一張圖片，放在最後面（商品還沒有圖片的話，這張就是封面） */
    @Transactional
    public AdminProductResponse addImage(Long productId, MultipartFile file) {
        // 先檢查格式、大小並存檔，再鎖商品：存檔要寫磁碟，不需要在鎖裡面做，鎖住的時間越短，
        // 顧客下單扣這個商品的庫存（也要鎖同一列）等得越少
        String newPath = imageStorageService.storeImage(file, IMAGE_SUB_DIR);
        afterRollback(() -> imageStorageService.delete(newPath));

        Product product = lockProduct(productId);
        List<ProductImage> images = new ArrayList<>(findImages(productId));
        if (images.size() >= MAX_IMAGES) {
            // 丟例外 → 交易 rollback → 上面登記的 afterRollback 把剛存的檔案刪掉
            throw new BusinessException(ErrorCode.TOO_MANY_PRODUCT_IMAGES);
        }
        images.add(productImageRepository.save(new ProductImage(productId, newPath, images.size())));
        return saveOrder(product, images);
    }

    /** 刪除一張圖片；刪的是封面的話，下一張自動變成封面 */
    @Transactional
    public AdminProductResponse deleteImage(Long productId, Long imageId) {
        Product product = lockProduct(productId);
        List<ProductImage> images = new ArrayList<>(findImages(productId));
        ProductImage target = findIn(images, imageId);

        images.remove(target);
        productImageRepository.delete(target);
        afterCommit(() -> imageStorageService.delete(target.getImagePath()));
        return saveOrder(product, images);
    }

    /**
     * 把圖片移到指定位置（0 = 封面）。超過最後一個位置就放到最後。
     * 前端的「設為封面」「前移」「後移」都用這一個 API，後端不用為每個按鈕各寫一支。
     */
    @Transactional
    public AdminProductResponse moveImage(Long productId, Long imageId, int position) {
        Product product = lockProduct(productId);
        List<ProductImage> images = new ArrayList<>(findImages(productId));
        ProductImage target = findIn(images, imageId);

        images.remove(target);
        images.add(Math.min(position, images.size()), target);
        return saveOrder(product, images);
    }

    // ===== helpers =====

    private Product lockProduct(Long productId) {
        return productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new NotFoundException("找不到商品"));
    }

    private List<ProductImage> findImages(Long productId) {
        return productImageRepository.findByProductIdOrderBySortOrderAscIdAsc(productId);
    }

    /** 圖片要屬於「網址上的這個商品」：不然改 A 商品的網址就能刪掉 B 商品的圖片 */
    private static ProductImage findIn(List<ProductImage> images, Long imageId) {
        return images.stream()
                .filter(image -> image.getId().equals(imageId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("找不到圖片"));
    }

    /**
     * 依 list 的順序重新編號 0..n-1，並把第 1 張同步到 products.image_path（封面）。
     * 只改到有變動的列：ProductImage 是受管理的 entity，setSortOrder 後 Hibernate 在 flush 時自動 UPDATE（dirty checking）。
     */
    private AdminProductResponse saveOrder(Product product, List<ProductImage> images) {
        for (int i = 0; i < images.size(); i++) {
            images.get(i).setSortOrder(i);
        }
        product.setImagePath(images.isEmpty() ? null : images.getFirst().getImagePath());
        productCacheEvictor.evictProduct(product.getId());
        // Product 有 @DynamicUpdate：這裡只會 UPDATE image_path（和 updated_at），不會寫回舊的 stock
        Product saved = productRepository.saveAndFlush(product);
        return AdminProductResponse.from(saved, images);
    }

    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    private static void afterRollback(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    action.run();
                }
            }
        });
    }
}
