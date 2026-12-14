package com.linnea.tradingagent.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.dto.ReportCreateRequest;
import com.linnea.tradingagent.entity.Report;
import com.linnea.tradingagent.service.CommunityService;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final CommunityService communityService;

    public ReportController(CommunityService communityService) {
        this.communityService = communityService;
    }

    @GetMapping
    public ApiResponse<List<Report>> list() {
        return ApiResponse.ok(communityService.reportList());
    }

    @PostMapping
    public ApiResponse<Report> create(@RequestBody ReportCreateRequest request) {
        return ApiResponse.ok(communityService.createReport(AuthContext.requireUserId(), request));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<Report> status(@PathVariable String id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok(communityService.reportStatus(id, body.getOrDefault("status", "已处理")));
    }
}
