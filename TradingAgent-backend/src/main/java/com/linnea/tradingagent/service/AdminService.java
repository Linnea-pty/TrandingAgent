package com.linnea.tradingagent.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.dto.Finding;
import com.linnea.tradingagent.entity.AgentTask;
import com.linnea.tradingagent.entity.Conversation;
import com.linnea.tradingagent.entity.MessageEntity;
import com.linnea.tradingagent.entity.ModerationFindingEntity;
import com.linnea.tradingagent.entity.MonitorAlert;
import com.linnea.tradingagent.entity.Order;
import com.linnea.tradingagent.entity.Post;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.entity.Report;
import com.linnea.tradingagent.entity.User;
import com.linnea.tradingagent.entity.UserProfile;
import com.linnea.tradingagent.entity.Wanted;
import com.linnea.tradingagent.mapper.ConversationMapper;
import com.linnea.tradingagent.mapper.MessageMapper;
import com.linnea.tradingagent.mapper.ModerationFindingMapper;
import com.linnea.tradingagent.mapper.MonitorAlertMapper;
import com.linnea.tradingagent.mapper.OrderMapper;
import com.linnea.tradingagent.mapper.PostMapper;
import com.linnea.tradingagent.mapper.ProductMapper;
import com.linnea.tradingagent.mapper.ReportMapper;
import com.linnea.tradingagent.mapper.UserMapper;
import com.linnea.tradingagent.mapper.WantedMapper;

@Service
public class AdminService {

    private final UserMapper userMapper;
    private final ProductMapper productMapper;
    private final OrderMapper orderMapper;
    private final ReportMapper reportMapper;
    private final WantedMapper wantedMapper;
    private final PostMapper postMapper;
    private final MonitorAlertMapper alertMapper;
    private final ModerationFindingMapper findingMapper;
    private final ConversationMapper conversationMapper;
    private final MessageMapper messageMapper;
    private final AgentService agentService;
    private final ModerationService moderationService;
    private final ProductService productService;
    private final ProfileAgentService profileAgentService;
    private final UserEventService userEventService;

    public AdminService(UserMapper userMapper, ProductMapper productMapper, OrderMapper orderMapper,
                        ReportMapper reportMapper, WantedMapper wantedMapper, PostMapper postMapper,
                        MonitorAlertMapper alertMapper, ModerationFindingMapper findingMapper,
                        ConversationMapper conversationMapper, MessageMapper messageMapper,
                        AgentService agentService, ModerationService moderationService,
                        ProductService productService, ProfileAgentService profileAgentService,
                        UserEventService userEventService) {
        this.userMapper = userMapper;
        this.productMapper = productMapper;
        this.orderMapper = orderMapper;
        this.reportMapper = reportMapper;
        this.wantedMapper = wantedMapper;
        this.postMapper = postMapper;
        this.alertMapper = alertMapper;
        this.findingMapper = findingMapper;
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.agentService = agentService;
        this.moderationService = moderationService;
        this.productService = productService;
        this.profileAgentService = profileAgentService;
        this.userEventService = userEventService;
    }

    public Map<String, Object> stats() {
        List<Order> orders = orderMapper.selectList(null);
        long gmv = orders.stream()
                .filter(o -> "已完成".equals(o.getStatus()))
                .mapToLong(o -> o.getPrice() == null ? 0 : o.getPrice())
                .sum();
        long completed = orders.stream().filter(o -> "已完成".equals(o.getStatus())).count();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("users", userMapper.selectCount(null));
        data.put("products", productMapper.selectCount(Wrappers.<Product>lambdaQuery().eq(Product::getStatus, "on")));
        data.put("orders", orders.size());
        data.put("gmv", gmv);
        data.put("completedOrders", completed);
        data.put("pendingProducts", productMapper.selectCount(
                Wrappers.<Product>lambdaQuery().eq(Product::getStatus, "review")));
        data.put("pendingReports", reportMapper.selectCount(
                Wrappers.<Report>lambdaQuery().eq(Report::getStatus, "待处理")));
        data.put("wanted", wantedMapper.selectCount(null));
        data.put("posts", postMapper.selectCount(null));
        List<User> users = userMapper.selectList(null);
        data.put("bannedUsers", users.stream().filter(u -> Boolean.TRUE.equals(u.getBanned())).count());
        return data;
    }

    /* ---------------------------------------------------------------- 审核端详情 */

    /** 风险观察详情：返回告警本身 + 目标对象（议价任务/商品/帖子/订单/会话）的完整上下文 */
    public Map<String, Object> alertDetail(String operatorId, String alertId) {
        requireAdmin(operatorId);
        MonitorAlert alert = alertMapper.selectById(alertId);
        if (alert == null) {
            throw BizException.notFound("风险观察记录不存在");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("alert", alert);
        data.put("context", buildTargetContext(alert.getTargetType(), alert.getTargetId()));
        return data;
    }

    /** 审核记录详情：返回完整审核结论（含提交内容快照）与关联的议价任务/会话上下文 */
    public Map<String, Object> findingDetail(String operatorId, String findingId) {
        requireAdmin(operatorId);
        ModerationFindingEntity row = findingMapper.selectById(findingId);
        if (row == null) {
            throw BizException.notFound("审核记录不存在");
        }
        Finding finding = moderationService.toFinding(row);
        Map<String, Object> context = new LinkedHashMap<>();
        if (row.getTaskId() != null && !row.getTaskId().isBlank()) {
            AgentTask task = agentService.adminGetTask(row.getTaskId());
            if (task != null) {
                context.put("task", task);
            }
        }
        if (row.getConversationId() != null && !row.getConversationId().isBlank()) {
            Map<String, Object> conversation = conversationContext(row.getConversationId());
            if (conversation != null) {
                context.put("conversation", conversation);
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("finding", finding);
        data.put("context", context);
        return data;
    }

    /** 订单详情补充：查看该订单对应的小谦议价过程（非 Agent 订单 task 为 null） */
    public Map<String, Object> orderNegotiation(String operatorId, String orderId) {
        requireAdmin(operatorId);
        Order order = orderMapper.selectById(orderId);
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("order", order);
        data.put("task", agentService.adminFindTaskByOrderId(orderId));
        return data;
    }

    /** 运营后台 · 用户管理详情页：画像标签、兴趣偏好、推理摘要与最近活跃时间 */
    public Map<String, Object> userProfile(String operatorId, String userId) {
        requireAdmin(operatorId);
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        UserProfile profile = profileAgentService.ensureProfile(userId);
        LocalDateTime lastActive = profile.getLastActiveAt() != null
                ? profile.getLastActiveAt() : userEventService.latestEventTime(userId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", userId);
        data.put("tags", profile.getTags() == null ? List.of() : profile.getTags());
        data.put("interests", profile.getInterests() == null ? List.of() : profile.getInterests());
        data.put("summary", profile.getSummary() == null ? "" : profile.getSummary());
        data.put("lastActiveAt", lastActive);
        data.put("lastReasonedAt", profile.getLastReasonedAt());
        data.put("version", profile.getVersion());
        return data;
    }

    private Map<String, Object> buildTargetContext(String targetType, String targetId) {
        Map<String, Object> context = new LinkedHashMap<>();
        if (targetType == null || targetId == null || targetId.isBlank()) {
            return context;
        }
        switch (targetType) {
            case "task" -> {
                AgentTask task = agentService.adminGetTask(targetId);
                if (task != null) {
                    context.put("task", task);
                }
            }
            case "product" -> {
                Product product = productMapper.selectById(targetId);
                if (product != null) {
                    context.put("product", productService.get(targetId));
                }
            }
            case "post" -> {
                Post post = postMapper.selectById(targetId);
                if (post != null) {
                    context.put("post", post);
                }
            }
            case "order" -> {
                Order order = orderMapper.selectById(targetId);
                if (order != null) {
                    context.put("order", order);
                    AgentTask task = agentService.adminFindTaskByOrderId(targetId);
                    if (task != null) {
                        context.put("task", task);
                    }
                }
            }
            case "conversation" -> {
                Map<String, Object> conversation = conversationContext(targetId);
                if (conversation != null) {
                    context.put("conversation", conversation);
                }
            }
            default -> {
                // 未知目标类型：仅返回告警基本信息
            }
        }
        return context;
    }

    private Map<String, Object> conversationContext(String conversationId) {
        Conversation conversation = conversationMapper.selectById(conversationId);
        if (conversation == null) {
            return null;
        }
        List<MessageEntity> rows = messageMapper.selectList(Wrappers.<MessageEntity>lambdaQuery()
                .eq(MessageEntity::getConversationId, conversationId)
                .orderByAsc(MessageEntity::getId));
        List<Map<String, Object>> messages = new ArrayList<>();
        for (MessageEntity row : rows) {
            boolean fromBuyer = "me".equals(row.getSender());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("speaker", fromBuyer ? "买家" : "卖家");
            item.put("senderId", fromBuyer ? conversation.getOwnerId() : conversation.getPeerId());
            item.put("text", row.getText());
            item.put("time", row.getTime());
            item.put("createdAt", row.getCreatedAt());
            messages.add(item);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", conversation.getId());
        data.put("buyerId", conversation.getOwnerId());
        data.put("sellerId", conversation.getPeerId());
        data.put("productId", conversation.getProductId());
        data.put("updatedAt", conversation.getUpdatedAt());
        data.put("messages", messages);
        return data;
    }

    private void requireAdmin(String operatorId) {
        User user = operatorId == null ? null : userMapper.selectById(operatorId);
        if (user == null || !"admin".equals(user.getRole())) {
            throw BizException.forbidden("仅运营账号可以查看审核详情");
        }
    }
}
