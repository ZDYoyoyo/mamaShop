package com.mamashop.product.controller;

import com.mamashop.common.config.OpenApiConfig;
import com.mamashop.common.response.ApiResponse;
import com.mamashop.common.response.PageResponse;
import com.mamashop.product.dto.AdminProductResponse;
import com.mamashop.product.dto.ProductCreateRequest;
import com.mamashop.product.dto.ProductImagePositionRequest;
import com.mamashop.product.dto.ProductStatusRequest;
import com.mamashop.product.dto.ProductUpdateRequest;
import com.mamashop.product.dto.StockAdjustRequest;
import com.mamashop.product.entity.ProductStatus;
import com.mamashop.product.service.AdminProductImageService;
import com.mamashop.product.service.AdminProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 後台商品管理。商品不提供刪除：舊訂單明細會參照商品，不再販售就下架。 */
@Tag(name = "後台：商品", description = "限管理員")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@RestController
@RequestMapping("/api/admin/products")
public class AdminProductController {

    private final AdminProductService adminProductService;
    private final AdminProductImageService adminProductImageService;

    public AdminProductController(AdminProductService adminProductService,
                                  AdminProductImageService adminProductImageService) {
        this.adminProductService = adminProductService;
        this.adminProductImageService = adminProductImageService;
    }

    /** 商品列表（含下架）。例如：GET /api/admin/products?status=OFF_SALE&page=1 */
    @Operation(summary = "商品列表（含下架）")
    @GetMapping
    public ApiResponse<PageResponse<AdminProductResponse>> list(
            @RequestParam(required = false) @Positive Long categoryId,
            @RequestParam(required = false) @Size(max = 50) String keyword,
            @RequestParam(required = false) ProductStatus status,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.ok(adminProductService.search(categoryId, keyword, status, page, size));
    }

    @Operation(summary = "商品詳情")
    @GetMapping("/{id}")
    public ApiResponse<AdminProductResponse> get(@PathVariable @Positive Long id) {
        return ApiResponse.ok(adminProductService.get(id));
    }

    @Operation(summary = "新增商品（預設下架）")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AdminProductResponse> create(@Valid @RequestBody ProductCreateRequest request) {
        return ApiResponse.ok(adminProductService.create(request));
    }

    /** 修改基本資料（分類、名稱、描述、價格） */
    @Operation(summary = "修改商品基本資料（不含庫存與狀態）")
    @PutMapping("/{id}")
    public ApiResponse<AdminProductResponse> update(@PathVariable @Positive Long id,
                                                    @Valid @RequestBody ProductUpdateRequest request) {
        return ApiResponse.ok(adminProductService.update(id, request));
    }

    /** 上架／下架：{"status": "ON_SALE"} */
    @Operation(summary = "上架／下架")
    @PatchMapping("/{id}/status")
    public ApiResponse<AdminProductResponse> changeStatus(@PathVariable @Positive Long id,
                                                          @Valid @RequestBody ProductStatusRequest request) {
        return ApiResponse.ok(adminProductService.changeStatus(id, request.status()));
    }

    /** 調整庫存：{"delta": 5} 進貨 5 件、{"delta": -2} 減少 2 件 */
    @Operation(summary = "調整庫存（增減量）")
    @PatchMapping("/{id}/stock")
    public ApiResponse<AdminProductResponse> adjustStock(@PathVariable @Positive Long id,
                                                         @Valid @RequestBody StockAdjustRequest request) {
        return ApiResponse.ok(adminProductService.adjustStock(id, request.delta()));
    }

    // ===== 圖片（最多 8 張，第 1 張是封面）。每個操作都回傳整個商品（含排好順序的 images），前端直接換掉畫面上的資料 =====

    /** 新增一張圖片，放在最後（multipart/form-data，欄位名稱 file） */
    @Operation(summary = "新增商品圖片（JPG、PNG、WebP，10MB 以內，最多 8 張）")
    @PostMapping(value = "/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<AdminProductResponse> addImage(@PathVariable @Positive Long id,
                                                      @RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(adminProductImageService.addImage(id, file));
    }

    @Operation(summary = "刪除商品圖片（刪掉封面的話，下一張變封面）")
    @DeleteMapping("/{id}/images/{imageId}")
    public ApiResponse<AdminProductResponse> deleteImage(@PathVariable @Positive Long id,
                                                         @PathVariable @Positive Long imageId) {
        return ApiResponse.ok(adminProductImageService.deleteImage(id, imageId));
    }

    /** 調整順序：{"position": 0} 設為封面；前移／後移送目前位置 -1／+1 */
    @Operation(summary = "調整商品圖片順序（position 0 = 封面）")
    @PatchMapping("/{id}/images/{imageId}/position")
    public ApiResponse<AdminProductResponse> moveImage(@PathVariable @Positive Long id,
                                                       @PathVariable @Positive Long imageId,
                                                       @Valid @RequestBody ProductImagePositionRequest request) {
        return ApiResponse.ok(adminProductImageService.moveImage(id, imageId, request.position()));
    }
}
