package com.linnea.tradingagent.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.service.AgentService;

@RestController
@RequestMapping("/api/monitor")
public class MonitorController {

    private final AgentService agentService;

    public MonitorController(AgentService agentService) {
        this.agentService = agentService;
    }

    @GetMapping("/tasks/{taskId}/health")
    public ApiResponse<Map<String, Object>> health(@PathVariable String taskId) {
        return ApiResponse.ok(agentService.health(AuthContext.requireUserId(), taskId));
    }
}
