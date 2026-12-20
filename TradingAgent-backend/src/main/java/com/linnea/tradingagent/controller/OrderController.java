package com.linnea.tradingagent.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.dto.OrderCreateRequest;
import com.linnea.tradingagent.entity.Order;
import com.linnea.tradingagent.service.OrderService;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public ApiResponse<List<Order>> list(@RequestParam(required = false) String side) {
        return ApiResponse.ok(orderService.list(AuthContext.requireUserId(), side));
    }

    @GetMapping("/{id}")
    public ApiResponse<Order> get(@PathVariable String id) {
        return ApiResponse.ok(orderService.get(AuthContext.requireUserId(), id));
    }

    @PostMapping
    public ApiResponse<Order> create(@RequestBody OrderCreateRequest request) {
        return ApiResponse.ok(orderService.create(AuthContext.requireUserId(), request));
    }

    @PostMapping("/{id}/advance")
    public ApiResponse<Order> advance(@PathVariable String id) {
        return ApiResponse.ok(orderService.advance(AuthContext.requireUserId(), id, false));
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<Order> cancel(@PathVariable String id) {
        return ApiResponse.ok(orderService.cancel(AuthContext.requireUserId(), id, false));
    }

    @PostMapping("/{id}/dispute")
    public ApiResponse<Order> dispute(@PathVariable String id) {
        return ApiResponse.ok(orderService.dispute(AuthContext.requireUserId(), id));
    }
}
