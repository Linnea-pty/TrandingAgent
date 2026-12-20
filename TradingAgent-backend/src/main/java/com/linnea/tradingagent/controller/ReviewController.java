package com.linnea.tradingagent.controller;

import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.dto.ReviewCreateRequest;
import com.linnea.tradingagent.entity.Review;
import com.linnea.tradingagent.service.ReviewService;

@RestController
@RequestMapping("/api/reviews")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping("/received")
    public ApiResponse<List<Review>> received() {
        return ApiResponse.ok(reviewService.received(AuthContext.requireUserId()));
    }

    @GetMapping
    public ApiResponse<List<Review>> all() {
        return ApiResponse.ok(reviewService.all());
    }

    @PostMapping
    public ApiResponse<Review> create(@RequestBody ReviewCreateRequest request) {
        return ApiResponse.ok(reviewService.create(AuthContext.requireUserId(), request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        reviewService.delete(AuthContext.requireUserId(), id);
        return ApiResponse.ok();
    }
}
