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
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.dto.NoticeCreateRequest;
import com.linnea.tradingagent.entity.Banner;
import com.linnea.tradingagent.entity.Notice;
import com.linnea.tradingagent.service.CommunityService;

@RestController
@RequestMapping("/api")
public class ContentController {

    private final CommunityService communityService;

    public ContentController(CommunityService communityService) {
        this.communityService = communityService;
    }

    @GetMapping("/banners")
    public ApiResponse<List<Banner>> banners() {
        return ApiResponse.ok(communityService.bannerList());
    }

    @PostMapping("/banners")
    public ApiResponse<Banner> saveBanner(@RequestBody Banner banner) {
        return ApiResponse.ok(communityService.saveBanner(banner));
    }

    @PatchMapping("/banners/{id}/toggle")
    public ApiResponse<Banner> toggleBanner(@PathVariable String id) {
        return ApiResponse.ok(communityService.toggleBanner(id));
    }

    @DeleteMapping("/banners/{id}")
    public ApiResponse<Void> deleteBanner(@PathVariable String id) {
        communityService.deleteBanner(id);
        return ApiResponse.ok();
    }

    @GetMapping("/notices")
    public ApiResponse<List<Notice>> notices() {
        return ApiResponse.ok(communityService.noticeList());
    }

    @PostMapping("/notices")
    public ApiResponse<Notice> addNotice(@RequestBody NoticeCreateRequest request) {
        return ApiResponse.ok(communityService.addNotice(request.text()));
    }

    @DeleteMapping("/notices/{id}")
    public ApiResponse<Void> deleteNotice(@PathVariable String id) {
        communityService.deleteNotice(id);
        return ApiResponse.ok();
    }

    @GetMapping("/content/settings")
    public ApiResponse<Map<String, Object>> contentSettings() {
        return ApiResponse.ok(communityService.contentSettings());
    }

    @PutMapping("/content/settings")
    public ApiResponse<Map<String, Object>> saveContentSettings(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(communityService.saveContentSettings(body));
    }
}
