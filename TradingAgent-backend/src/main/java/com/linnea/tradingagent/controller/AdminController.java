package com.linnea.tradingagent.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.entity.Order;
import com.linnea.tradingagent.service.AdminService;
import com.linnea.tradingagent.service.OrderService;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;
    private final OrderService orderService;

    public AdminController(AdminService adminService, OrderService orderService) {
        this.adminService = adminService;
        this.orderService = orderService;
    }

    @GetMapping("/stats")
    public ApiResponse<Map<String, Object>> stats() {
        return ApiResponse.ok(adminService.stats());
    }

    @GetMapping("/orders")
    public ApiResponse<List<Order>> orders() {
        return ApiResponse.ok(orderService.all());
    }

    @PostMapping("/orders/{id}/advance")
    public ApiResponse<Order> advance(@PathVariable String id) {
        return ApiResponse.ok(orderService.advance(AuthContext.requireUserId(), id, true));
    }

    @PostMapping("/orders/{id}/cancel")
    public ApiResponse<Order> cancel(@PathVariable String id) {
        return ApiResponse.ok(orderService.cancel(AuthContext.requireUserId(), id, true));
    }

    /** 运营后台 · 用户管理详情页的画像信息 */
    @GetMapping("/users/{id}/profile")
    public ApiResponse<Map<String, Object>> userProfile(@PathVariable String id) {
        return ApiResponse.ok(adminService.userProfile(AuthContext.requireUserId(), id));
    }

    /** 审核端 · 风险观察详情：告警 + 目标对象（含议价过程） */
    @GetMapping("/monitor/alerts/{id}")
    public ApiResponse<Map<String, Object>> alertDetail(@PathVariable String id) {
        return ApiResponse.ok(adminService.alertDetail(AuthContext.requireUserId(), id));
    }

    /** 审核端 · 审核记录详情：完整审核结论 + 提交内容 + 关联上下文 */
    @GetMapping("/moderation/findings/{id}")
    public ApiResponse<Map<String, Object>> findingDetail(@PathVariable String id) {
        return ApiResponse.ok(adminService.findingDetail(AuthContext.requireUserId(), id));
    }

    /** 审核端 · 订单对应的 Agent 议价过程 */
    @GetMapping("/orders/{id}/negotiation")
    public ApiResponse<Map<String, Object>> orderNegotiation(@PathVariable String id) {
        return ApiResponse.ok(adminService.orderNegotiation(AuthContext.requireUserId(), id));
    }
}
