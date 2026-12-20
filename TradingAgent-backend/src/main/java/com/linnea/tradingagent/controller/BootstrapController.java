package com.linnea.tradingagent.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.service.AdminService;
import com.linnea.tradingagent.service.AgentService;
import com.linnea.tradingagent.service.ChatService;
import com.linnea.tradingagent.service.CommunityService;
import com.linnea.tradingagent.service.OrderService;
import com.linnea.tradingagent.service.ProductService;
import com.linnea.tradingagent.service.ReviewService;
import com.linnea.tradingagent.service.UserService;

@RestController
@RequestMapping("/api")
public class BootstrapController {

    private final UserService userService;
    private final ProductService productService;
    private final OrderService orderService;
    private final CommunityService communityService;
    private final ChatService chatService;
    private final ReviewService reviewService;
    private final AdminService adminService;
    private final AgentService agentService;

    public BootstrapController(UserService userService, ProductService productService,
                               OrderService orderService, CommunityService communityService,
                               ChatService chatService, ReviewService reviewService,
                               AdminService adminService, AgentService agentService) {
        this.userService = userService;
        this.productService = productService;
        this.orderService = orderService;
        this.communityService = communityService;
        this.chatService = chatService;
        this.reviewService = reviewService;
        this.adminService = adminService;
        this.agentService = agentService;
    }

    @GetMapping("/bootstrap")
    public ApiResponse<Map<String, Object>> bootstrap() {
        String userId = AuthContext.requireUserId();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", userId);
        data.put("me", userService.me(userId));
        data.put("users", userService.list(null));
        data.put("products", productService.list(null, null, null, null, null, null,
                null, null, "latest", "all", 1, 500).getItems());
        data.put("orders", orderService.list(userId, null));
        data.put("wanted", communityService.wantedList());
        data.put("posts", communityService.postList());
        data.put("conversations", chatService.list(userId));
        data.put("reviews", reviewService.all());
        data.put("reports", communityService.reportList());
        data.put("banners", communityService.bannerList());
        data.put("notices", communityService.noticeList());
        data.put("contentSettings", communityService.contentSettings());
        data.put("favorites", productService.favoriteIds(userId));
        data.put("favoriteProducts", productService.favorites(userId));
        data.put("stats", adminService.stats());
        data.put("agentSummary", agentService.summary(userId));
        data.put("agentTasks", agentService.listTasks(userId));
        return ApiResponse.ok(data);
    }

    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        return ApiResponse.ok(Map.of("status", "up"));
    }
}
