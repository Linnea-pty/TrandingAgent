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
}
