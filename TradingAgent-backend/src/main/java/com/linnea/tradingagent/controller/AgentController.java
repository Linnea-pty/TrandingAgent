package com.linnea.tradingagent.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.dto.AnswerSubmitRequest;
import com.linnea.tradingagent.dto.ConfirmDealRequest;
import com.linnea.tradingagent.dto.CreateTaskRequest;
import com.linnea.tradingagent.dto.PatchTaskRequest;
import com.linnea.tradingagent.dto.RestartTaskRequest;
import com.linnea.tradingagent.dto.SellerNegotiation;
import com.linnea.tradingagent.entity.AgentTask;
import com.linnea.tradingagent.entity.Order;
import com.linnea.tradingagent.service.AgentService;
import com.linnea.tradingagent.service.SseHub;

@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private final AgentService agentService;
    private final SseHub sseHub;

    public AgentController(AgentService agentService, SseHub sseHub) {
        this.agentService = agentService;
        this.sseHub = sseHub;
    }

    @PostMapping("/tasks")
    public ApiResponse<Map<String, Object>> create(@RequestBody CreateTaskRequest request) {
        AgentTask task = agentService.createTask(AuthContext.requireUserId(), request.rawInput());
        return ApiResponse.ok(Map.of("task", task));
    }

    @PostMapping("/tasks/{taskId}/answers")
    public ApiResponse<Map<String, Object>> answers(@PathVariable String taskId,
                                                    @RequestBody AnswerSubmitRequest request) {
        return ApiResponse.ok(Map.of("task", agentService.answer(AuthContext.requireUserId(), taskId, request)));
    }

    @GetMapping("/tasks")
    public ApiResponse<Map<String, Object>> list() {
        List<AgentTask> tasks = agentService.listTasks(AuthContext.requireUserId());
        return ApiResponse.ok(Map.of("items", tasks, "total", tasks.size()));
    }

    @GetMapping("/tasks/{taskId}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable String taskId) {
        return ApiResponse.ok(Map.of("task", agentService.getTask(AuthContext.requireUserId(), taskId)));
    }

    @PostMapping("/tasks/{taskId}/confirm")
    public ApiResponse<Map<String, Object>> confirm(@PathVariable String taskId,
                                                    @RequestBody(required = false) ConfirmDealRequest request) {
        Order order = agentService.confirmDeal(AuthContext.requireUserId(), taskId, request);
        return ApiResponse.ok(Map.of("order", order));
    }

    @PostMapping("/tasks/{taskId}/abort")
    public ApiResponse<Map<String, Object>> abort(@PathVariable String taskId) {
        return ApiResponse.ok(Map.of("task", agentService.abort(AuthContext.requireUserId(), taskId)));
    }

    @PatchMapping("/tasks/{taskId}")
    public ApiResponse<Map<String, Object>> patch(@PathVariable String taskId,
                                                  @RequestBody PatchTaskRequest request) {
        return ApiResponse.ok(Map.of("task", agentService.patch(AuthContext.requireUserId(), taskId, request)));
    }

    @PostMapping("/tasks/{taskId}/restart")
    public ApiResponse<Map<String, Object>> restart(@PathVariable String taskId,
                                                    @RequestBody RestartTaskRequest request) {
        return ApiResponse.ok(Map.of("task", agentService.restart(AuthContext.requireUserId(), taskId, request)));
    }

    @PostMapping("/tasks/{taskId}/wanted-decision")
    public ApiResponse<Map<String, Object>> wantedDecision(@PathVariable String taskId,
                                                           @RequestParam(defaultValue = "false") boolean publish) {
        return ApiResponse.ok(Map.of("task",
                agentService.decideWanted(AuthContext.requireUserId(), taskId, publish)));
    }

    @GetMapping("/summary")
    public ApiResponse<Map<String, Object>> summary() {
        return ApiResponse.ok(agentService.summary(AuthContext.requireUserId()));
    }

    @GetMapping("/seller/negotiations")
    public ApiResponse<Map<String, Object>> sellerNegotiations() {
        List<SellerNegotiation> items = agentService.sellerNegotiations(AuthContext.requireUserId());
        return ApiResponse.ok(Map.of("items", items, "total", items.size()));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        String userId = AuthContext.requireUserId();
        List<AgentTask> tasks = agentService.listTasks(userId);
        SseEmitter emitter = sseHub.subscribeUser(userId);
        sseHub.sendSnapshot(emitter, null, tasks);
        return emitter;
    }

    @GetMapping(value = "/tasks/{taskId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter taskStream(@PathVariable String taskId) {
        String userId = AuthContext.requireUserId();
        AgentTask task = agentService.getTask(userId, taskId);
        SseEmitter emitter = sseHub.subscribeTask(taskId);
        sseHub.sendSnapshot(emitter, taskId, List.of(task));
        return emitter;
    }
}
