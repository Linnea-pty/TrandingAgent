package com.linnea.tradingagent.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.dto.WantedCreateRequest;
import com.linnea.tradingagent.entity.Wanted;
import com.linnea.tradingagent.service.CommunityService;

@RestController
@RequestMapping("/api/wanted")
public class WantedController {

    private final CommunityService communityService;

    public WantedController(CommunityService communityService) {
        this.communityService = communityService;
    }

    @GetMapping
    public ApiResponse<List<Wanted>> list() {
        return ApiResponse.ok(communityService.wantedList());
    }

    @PostMapping
    public ApiResponse<Wanted> create(@RequestBody WantedCreateRequest request) {
        return ApiResponse.ok(communityService.createWanted(AuthContext.requireUserId(), request));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<Wanted> status(@PathVariable String id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok(communityService.wantedStatus(
                id, body.getOrDefault("status", "招募中"), AuthContext.requireUserId()));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        communityService.deleteWanted(id, AuthContext.requireUserId());
        return ApiResponse.ok();
    }
}
