package com.linnea.tradingagent.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.service.RecommendationService;

@RestController
@RequestMapping("/api/agent")
public class RecommendationController {

    private final RecommendationService recommendationService;

    public RecommendationController(RecommendationService recommendationService) {
        this.recommendationService = recommendationService;
    }

    @GetMapping("/recommendations")
    public ApiResponse<Map<String, Object>> recommendations(@RequestParam(defaultValue = "8") int limit) {
        return ApiResponse.ok(recommendationService.forUser(AuthContext.requireUserId(), limit));
    }

    /** 推荐卡「不感兴趣」：作为负向信号回流画像 Agent，下一轮推理避开同类 */
    @PostMapping("/recommendations/dismiss")
    public ApiResponse<Map<String, Object>> dismiss(@RequestBody Map<String, String> body) {
        return ApiResponse.ok(recommendationService.dismiss(
                AuthContext.requireUserId(), body == null ? null : body.get("productId")));
    }
}
