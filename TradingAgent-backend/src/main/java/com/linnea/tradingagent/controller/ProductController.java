package com.linnea.tradingagent.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.common.PageResult;
import com.linnea.tradingagent.dto.ProductRequest;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.service.ProductService;

@RestController
@RequestMapping("/api")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping("/products")
    public ApiResponse<PageResult<Product>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String condition,
            @RequestParam(required = false) String campus,
            @RequestParam(required = false) Integer priceMin,
            @RequestParam(required = false) Integer priceMax,
            @RequestParam(required = false) Integer days,
            @RequestParam(required = false) Boolean onlyVerified,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "100") int size) {
        return ApiResponse.ok(productService.list(keyword, category, condition, campus, priceMin, priceMax,
                days, onlyVerified, sort, status, page, size));
    }

    @GetMapping("/products/{id}")
    public ApiResponse<Product> get(@PathVariable String id) {
        return ApiResponse.ok(productService.get(id));
    }

    @GetMapping("/products/{id}/related")
    public ApiResponse<List<Product>> related(@PathVariable String id) {
        return ApiResponse.ok(productService.related(id, 4));
    }

    @PostMapping("/products/{id}/view")
    public ApiResponse<Void> view(@PathVariable String id) {
        productService.recordView(AuthContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    @PostMapping("/products")
    public ApiResponse<Product> create(@RequestBody ProductRequest request) {
        return ApiResponse.ok(productService.create(AuthContext.requireUserId(), request));
    }

    @PutMapping("/products/{id}")
    public ApiResponse<Product> update(@PathVariable String id, @RequestBody ProductRequest request) {
        return ApiResponse.ok(productService.update(AuthContext.requireUserId(), id, request));
    }

    @DeleteMapping("/products/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        productService.delete(AuthContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    @DeleteMapping("/admin/products/{id}")
    public ApiResponse<Void> adminDelete(@PathVariable String id) {
        productService.adminDelete(AuthContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    @PatchMapping("/products/{id}/status")
    public ApiResponse<Product> status(@PathVariable String id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok(productService.updateStatus(
                AuthContext.requireUserId(), id, body.getOrDefault("status", "on")));
    }

    @GetMapping("/favorites")
    public ApiResponse<List<Product>> favorites() {
        return ApiResponse.ok(productService.favorites(AuthContext.requireUserId()));
    }

    @GetMapping("/favorites/ids")
    public ApiResponse<List<String>> favoriteIds() {
        return ApiResponse.ok(productService.favoriteIds(AuthContext.requireUserId()));
    }

    @PostMapping("/favorites/{productId}/toggle")
    public ApiResponse<Map<String, Object>> toggleFavorite(@PathVariable String productId) {
        return ApiResponse.ok(productService.toggleFavorite(AuthContext.requireUserId(), productId));
    }

    @DeleteMapping("/favorites")
    public ApiResponse<Void> clearFavorites() {
        productService.clearFavorites(AuthContext.requireUserId());
        return ApiResponse.ok();
    }
}
