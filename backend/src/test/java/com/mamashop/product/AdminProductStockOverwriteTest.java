package com.mamashop.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

import com.mamashop.category.entity.Category;
import com.mamashop.category.repository.CategoryRepository;
import com.mamashop.product.cache.ProductCacheEvictor;
import com.mamashop.product.dto.ProductUpdateRequest;
import com.mamashop.product.entity.Product;
import com.mamashop.product.entity.ProductStatus;
import com.mamashop.product.repository.ProductRepository;
import com.mamashop.product.service.AdminProductService;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 後台改商品資料時，不能把「載入當下的庫存」寫回資料庫（lost update）。
 *
 * <p>重現方式：AdminProductService 在「載入商品」和「saveAndFlush」之間會呼叫 productCacheEvictor.evictProduct。
 * 這裡把它換成 mock，在那個時間點用另一個交易（REQUIRES_NEW）模擬顧客下單扣 3 件並 commit。
 * 修正前 Product 沒有 @DynamicUpdate，Hibernate 的 UPDATE 會帶上所有欄位（含舊的 stock=10），
 * 顧客扣掉的 3 件就被蓋掉，最後庫存變回 10。
 *
 * <p>不加 @Transactional：要讓兩個交易真的各自 commit，資料在 @AfterEach 自己清掉。
 */
@SpringBootTest
class AdminProductStockOverwriteTest {

    @Autowired
    private AdminProductService adminProductService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private ProductCacheEvictor productCacheEvictor;

    private Category category;
    private Product product;

    @BeforeEach
    void setUp() {
        category = new Category();
        category.setName("庫存覆蓋測試分類");
        category = categoryRepository.save(category);

        product = new Product();
        product.setCategory(category);
        product.setName("庫存覆蓋測試商品");
        product.setPrice(new BigDecimal("100"));
        product.setStock(10);
        product.setStatus(ProductStatus.ON_SALE);
        product = productRepository.save(product);

        // 後台交易「載入商品之後、寫回之前」：另一個交易扣 3 件並 commit（模擬顧客同時下單）
        TransactionTemplate orderTx = new TransactionTemplate(transactionManager);
        orderTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        doAnswer(invocation -> orderTx.execute(status ->
                productRepository.decreaseStock(product.getId(), 3, ProductStatus.ON_SALE, Instant.now())))
                .when(productCacheEvictor).evictProduct(anyLong());
    }

    @AfterEach
    void tearDown() {
        productRepository.deleteById(product.getId());
        categoryRepository.deleteById(category.getId());
    }

    @Test
    void updateDoesNotOverwriteConcurrentStockDeduction() {
        adminProductService.update(product.getId(),
                new ProductUpdateRequest(category.getId(), "改過的名稱", "說明", new BigDecimal("120")));

        assertThat(stockInDatabase()).isEqualTo(7);
    }

    @Test
    void changeStatusDoesNotOverwriteConcurrentStockDeduction() {
        adminProductService.changeStatus(product.getId(), ProductStatus.OFF_SALE);

        assertThat(stockInDatabase()).isEqualTo(7);
    }

    private int stockInDatabase() {
        return productRepository.findById(product.getId()).orElseThrow().getStock();
    }
}
