package com.mamashop.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.mamashop.category.entity.Category;
import com.mamashop.category.repository.CategoryRepository;
import com.mamashop.product.entity.Product;
import com.mamashop.product.entity.ProductStatus;
import com.mamashop.common.exception.BusinessException;
import com.mamashop.product.repository.ProductImageRepository;
import com.mamashop.product.repository.ProductRepository;
import com.mamashop.product.service.AdminProductImageService;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 商品圖片（最多 8 張，第 1 張是封面）。這個測試刻意「不」加 @Transactional：
 * 刪掉的圖片檔要在交易 commit 之後才刪除，測試交易最後會 rollback，就測不到這個行為。
 * 所以資料改在 @AfterEach 自己清掉，圖片存到暫存目錄。
 */
@SpringBootTest(properties = {
        "app.upload.dir=${java.io.tmpdir}/mamashop-test-uploads",
        // 程式內的大小檢查設小一點，方便測「檔案太大」
        "app.upload.max-image-size=20KB"
})
@AutoConfigureMockMvc
@WithMockUser(roles = "ADMIN")
class ProductImageUploadTest {

    private static final Path UPLOAD_DIR = Paths.get(System.getProperty("java.io.tmpdir"), "mamashop-test-uploads");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductImageRepository productImageRepository;

    @Autowired
    private AdminProductImageService adminProductImageService;

    private Category category;
    private Product product;

    @BeforeEach
    void setUp() {
        category = new Category();
        category.setName("圖片測試分類");
        category = categoryRepository.save(category);

        product = productRepository.save(newProduct("圖片測試商品"));
    }

    @AfterEach
    void cleanUp() {
        productRepository.deleteById(product.getId());
        categoryRepository.deleteById(category.getId());
    }

    @Test
    void uploadPng_savesWithUuidName_andIsPubliclyReadable() throws Exception {
        String body = upload(new MockMultipartFile("file", "我的照片.png", "image/png", png(10)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imageUrl").value(org.hamcrest.Matchers.matchesPattern(
                        "/uploads/products/[0-9a-f\\-]{36}\\.png")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String imageUrl = JsonPath.read(body, "$.data.imageUrl");

        // 檔案真的存在上傳目錄
        assertThat(UPLOAD_DIR.resolve(imageUrl.substring("/uploads/".length()))).exists();

        // 不用登入就能讀圖片，Content-Type 正確
        mockMvc.perform(get(imageUrl).with(anonymous()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"));

        // 前台商品 API 也回傳同一個網址
        mockMvc.perform(get("/api/products/" + product.getId()))
                .andExpect(jsonPath("$.data.imageUrl").value(imageUrl));
    }

    @Test
    void multipleImages_firstIsCover_detailListsAllInOrder() throws Exception {
        String first = imageUrlOf(upload(png("a.png", 10)));
        String body = upload(png("b.png", 12)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        // 第 2 張加在後面，封面還是第 1 張
        assertThat((String) JsonPath.read(body, "$.data.imageUrl")).isEqualTo(first);
        List<String> urls = JsonPath.read(body, "$.data.images[*].url");
        assertThat(urls).hasSize(2).first().isEqualTo(first);

        mockMvc.perform(get("/api/products/" + product.getId()))
                .andExpect(jsonPath("$.data.imageUrl").value(first))
                .andExpect(jsonPath("$.data.imageUrls.length()").value(2))
                .andExpect(jsonPath("$.data.imageUrls[0]").value(first))
                .andExpect(jsonPath("$.data.imageUrls[1]").value(urls.get(1)));
    }

    @Test
    void ninthImage_isRejected_andItsFileIsDeleted() throws Exception {
        for (int i = 0; i < AdminProductImageService.MAX_IMAGES; i++) {
            upload(png("p" + i + ".png", 10 + i)).andExpect(status().isOk());
        }
        long filesBefore = countFiles();

        upload(png("p9.png", 30))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("TOO_MANY_PRODUCT_IMAGES"));

        // 檔案在檢查張數之前就存了，交易 rollback 後要刪掉，不能留下沒人用的檔案
        assertThat(countFiles()).isEqualTo(filesBefore);
        assertThat(imageCount()).isEqualTo(AdminProductImageService.MAX_IMAGES);
    }

    /** 同一個商品同時上傳 12 張：只能成功 8 張（沒鎖商品的話，好幾個請求會同時數到 7 張而都通過） */
    @Test
    void concurrentUploads_neverExceedLimit() throws Exception {
        int threads = 12;
        long filesBefore = countFiles();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        int succeeded = 0;
        int rejected = 0;
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                MockMultipartFile file = png("c" + i + ".png", 10 + i);
                futures.add(pool.submit(() -> {
                    start.await();
                    return adminProductImageService.addImage(product.getId(), file);
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                try {
                    future.get(60, TimeUnit.SECONDS);
                    succeeded++;
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(BusinessException.class);
                    rejected++;
                }
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(succeeded).isEqualTo(AdminProductImageService.MAX_IMAGES);
        assertThat(rejected).isEqualTo(threads - AdminProductImageService.MAX_IMAGES);
        assertThat(imageCount()).isEqualTo(AdminProductImageService.MAX_IMAGES);
        // 被拒絕的 4 張，存好的檔案也要被刪掉
        assertThat(countFiles() - filesBefore).isEqualTo(AdminProductImageService.MAX_IMAGES);
    }

    @Test
    void moveImage_toPositionZero_becomesCover() throws Exception {
        upload(png("a.png", 10));
        upload(png("b.png", 11));
        String body = upload(png("c.png", 12)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<Integer> ids = JsonPath.read(body, "$.data.images[*].id");
        List<String> urls = JsonPath.read(body, "$.data.images[*].url");

        // 第 3 張設為封面 → 順序變成 c, a, b
        move(ids.get(2), 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imageUrl").value(urls.get(2)))
                .andExpect(jsonPath("$.data.images[*].id").value(contains(ids.get(2), ids.get(0), ids.get(1))));

        // 超過最後一個位置 → 放到最後：a, b, c → 這裡把 c 移到 99 → a, b, c
        move(ids.get(2), 99)
                .andExpect(jsonPath("$.data.imageUrl").value(urls.get(0)))
                .andExpect(jsonPath("$.data.images[*].id").value(contains(ids.get(0), ids.get(1), ids.get(2))));

        // 商品列表／購物車讀的 products.image_path 也跟著變
        assertThat(productRepository.findById(product.getId()).orElseThrow().getImagePath())
                .isEqualTo(urls.get(0).substring("/uploads/".length()));
    }

    @Test
    void deleteCover_nextBecomesCover_andFileIsDeletedAfterCommit() throws Exception {
        upload(png("a.png", 10));
        String body = upload(png("b.png", 11)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<Integer> ids = JsonPath.read(body, "$.data.images[*].id");
        List<String> urls = JsonPath.read(body, "$.data.images[*].url");
        Path coverFile = UPLOAD_DIR.resolve(urls.get(0).substring("/uploads/".length()));
        assertThat(coverFile).exists();

        delete(ids.get(0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imageUrl").value(urls.get(1)))
                .andExpect(jsonPath("$.data.images.length()").value(1));
        assertThat(coverFile).doesNotExist();

        // 最後一張也刪掉 → 沒有封面
        delete(ids.get(1)).andExpect(jsonPath("$.data.imageUrl").doesNotExist());
        assertThat(productRepository.findById(product.getId()).orElseThrow().getImagePath()).isNull();
    }

    @Test
    void imageOfAnotherProduct_isNotFound() throws Exception {
        String body = upload(png("a.png", 10)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Integer imageId = JsonPath.read(body, "$.data.images[0].id");
        Product other = productRepository.save(newProduct("別的商品"));
        try {
            // 網址寫別的商品 id：不能透過它刪掉、搬動這個商品的圖片
            mockMvc.perform(MockMvcRequestBuilders.delete(
                            "/api/admin/products/" + other.getId() + "/images/" + imageId))
                    .andExpect(status().isNotFound());
            mockMvc.perform(patch("/api/admin/products/" + other.getId() + "/images/" + imageId + "/position")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"position\":0}"))
                    .andExpect(status().isNotFound());
        } finally {
            productRepository.deleteById(other.getId());
        }
        assertThat(imageCount()).isEqualTo(1);
    }

    @Test
    void negativePosition_isRejected() throws Exception {
        String body = upload(png("a.png", 10)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Integer imageId = JsonPath.read(body, "$.data.images[0].id");

        move(imageId, -1).andExpect(status().isBadRequest());
    }

    @Test
    void fakeImage_isRejected_andNothingIsSaved() throws Exception {
        long filesBefore = countFiles();
        // 副檔名和 Content-Type 都說是 jpg，但內容其實是 HTML
        byte[] html = "<html><script>alert('xss')</script></html>".getBytes(StandardCharsets.UTF_8);

        upload(new MockMultipartFile("file", "cat.jpg", "image/jpeg", html))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_IMAGE"));

        assertThat(countFiles()).isEqualTo(filesBefore);
        assertThat(productRepository.findById(product.getId()).orElseThrow().getImagePath()).isNull();
    }

    @Test
    void tooLargeImage_returns413() throws Exception {
        // 隨機像素的 PNG 幾乎無法壓縮，200x200 大約 120KB，超過測試設定的 20KB
        upload(new MockMultipartFile("file", "big.png", "image/png", png(200)))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.error.code").value("FILE_TOO_LARGE"));
    }

    @Test
    void missingFile_returns400() throws Exception {
        mockMvc.perform(multipart("/api/admin/products/" + product.getId() + "/images"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("file"));
    }

    @Test
    @WithMockUser(roles = "USER")
    void customer_cannotUpload() throws Exception {
        upload(new MockMultipartFile("file", "a.png", "image/png", png(10)))
                .andExpect(status().isForbidden());
    }

    // ===== helpers =====

    private Product newProduct(String name) {
        Product p = new Product();
        p.setCategory(category);
        p.setName(name);
        p.setPrice(new BigDecimal("100"));
        p.setStock(1);
        p.setStatus(ProductStatus.ON_SALE);
        return p;
    }

    private ResultActions move(Integer imageId, int position) throws Exception {
        return mockMvc.perform(patch("/api/admin/products/" + product.getId() + "/images/" + imageId + "/position")
                .contentType(MediaType.APPLICATION_JSON).content("{\"position\":" + position + "}"));
    }

    private ResultActions delete(Integer imageId) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.delete(
                "/api/admin/products/" + product.getId() + "/images/" + imageId));
    }

    private long imageCount() {
        return productImageRepository.findByProductIdOrderBySortOrderAscIdAsc(product.getId()).size();
    }

    private static MockMultipartFile png(String name, int size) throws IOException {
        return new MockMultipartFile("file", name, "image/png", png(size));
    }

    private ResultActions upload(MockMultipartFile file) throws Exception {
        return mockMvc.perform(multipart("/api/admin/products/" + product.getId() + "/images").file(file));
    }

    private String imageUrlOf(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(body, "$.data.imageUrl");
    }

    /** 產生一張真的 PNG（隨機像素） */
    private static byte[] png(int size) throws IOException {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(size);
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                image.setRGB(x, y, random.nextInt());
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static long countFiles() throws IOException {
        Path dir = UPLOAD_DIR.resolve("products");
        if (!Files.exists(dir)) {
            return 0;
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.count();
        }
    }
}
