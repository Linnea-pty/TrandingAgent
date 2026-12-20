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
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.entity.MonitorAlert;
import com.linnea.tradingagent.service.AgentService;
import com.linnea.tradingagent.service.MonitorService;

@RestController
@RequestMapping("/api/monitor")
public class MonitorController {

    private final AgentService agentService;
    private final MonitorService monitorService;

    public MonitorController(AgentService agentService, MonitorService monitorService) {
        this.agentService = agentService;
        this.monitorService = monitorService;
    }

    @GetMapping("/tasks/{taskId}/health")
    public ApiResponse<Map<String, Object>> health(@PathVariable String taskId) {
        return ApiResponse.ok(agentService.health(AuthContext.requireUserId(), taskId));
    }

    /** 监控 Agent 写入的风险观察队列 */
    @GetMapping("/alerts")
    public ApiResponse<Map<String, Object>> alerts(@RequestParam(defaultValue = "open") String status,
                                                   @RequestParam(defaultValue = "all") String type,
                                                   @RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.ok(monitorService.alerts(status, type, limit));
    }

    /** 人工反馈回流：confirmed / false_positive */
    @PostMapping("/alerts/{id}/feedback")
    public ApiResponse<MonitorAlert> feedback(@PathVariable String id, @RequestBody Map<String, String> body) {
        String disposition = body == null ? null : body.get("disposition");
        return ApiResponse.ok(monitorService.feedback(id, disposition, AuthContext.requireUserId()));
    }
}
