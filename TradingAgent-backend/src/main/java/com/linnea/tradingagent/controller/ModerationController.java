package com.linnea.tradingagent.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.dto.ChatCheckRequest;
import com.linnea.tradingagent.dto.PublishCheckRequest;
import com.linnea.tradingagent.dto.PublishCheckResult;
import com.linnea.tradingagent.service.ModerationService;

@RestController
@RequestMapping("/api/moderation")
public class ModerationController {

    private final ModerationService moderationService;

    public ModerationController(ModerationService moderationService) {
        this.moderationService = moderationService;
    }

    @PostMapping("/publish-check")
    public ApiResponse<PublishCheckResult> publishCheck(@RequestBody PublishCheckRequest request) {
        return ApiResponse.ok(moderationService.checkPublish(request));
    }

    @PostMapping("/chat-check")
    public ApiResponse<Map<String, Object>> chatCheck(@RequestBody ChatCheckRequest request) {
        return ApiResponse.ok(moderationService.checkChat(request));
    }

    @GetMapping("/queue")
    public ApiResponse<Map<String, Object>> queue(@RequestParam(defaultValue = "all") String scene,
                                                  @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.ok(moderationService.queue(scene, limit));
    }

    @GetMapping("/snapshot/{productId}")
    public ApiResponse<Map<String, Object>> snapshot(@PathVariable String productId) {
        return ApiResponse.ok(moderationService.snapshot(productId));
    }
}
