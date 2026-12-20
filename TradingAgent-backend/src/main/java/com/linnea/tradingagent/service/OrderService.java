package com.linnea.tradingagent.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.common.TimeLabels;
import com.linnea.tradingagent.dto.OrderCreateRequest;
import com.linnea.tradingagent.dto.TimelineStep;
import com.linnea.tradingagent.entity.Order;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.entity.User;
import com.linnea.tradingagent.mapper.OrderMapper;
import com.linnea.tradingagent.mapper.ProductMapper;
import com.linnea.tradingagent.mapper.UserMapper;

@Service
public class OrderService {

    private final OrderMapper orderMapper;
    private final ProductMapper productMapper;
    private final UserMapper userMapper;
    private final ModerationService moderationService;
    private final MonitorService monitorService;
    private final UserEventService userEventService;
    private final ProfileAgentService profileAgentService;

    public OrderService(OrderMapper orderMapper, ProductMapper productMapper, UserMapper userMapper,
                        ModerationService moderationService, MonitorService monitorService,
                        UserEventService userEventService, ProfileAgentService profileAgentService) {
        this.orderMapper = orderMapper;
        this.productMapper = productMapper;
        this.userMapper = userMapper;
        this.moderationService = moderationService;
        this.monitorService = monitorService;
        this.userEventService = userEventService;
        this.profileAgentService = profileAgentService;
    }

    public Order create(String userId, OrderCreateRequest request) {
        Product product = productMapper.selectById(request.productId());
        if (product == null) {
            throw BizException.notFound("商品不存在");
        }
        if (!"on".equals(product.getStatus())) {
            throw BizException.conflict(40902, "商品已下架或售出");
        }
        if (product.getSellerId().equals(userId)) {
            throw BizException.badRequest("不能购买自己发布的商品");
        }
        Order order = new Order();
        order.setId(Ids.of("o"));
        order.setProductId(product.getId());
        order.setBuyerId(userId);
        order.setSellerId(product.getSellerId());
        order.setPrice(product.getPrice());
        order.setStatus("待确认");
        order.setCreatedAt(LocalDateTime.now());
        order.setMethod(request.method() == null || request.method().isBlank() ? "校内面交" : request.method());
        order.setLocation(request.location() == null ? "" : request.location());
        order.setNote(request.note() == null ? "" : request.note());
        order.setReviewed(false);
        order.setDisputed(false);
        String now = TimeLabels.mdhm(order.getCreatedAt());
        order.setTimeline(List.of(
                new TimelineStep("买家下单", now, true),
                new TimelineStep("卖家确认", "等待卖家确认", false),
                new TimelineStep("约定面交", "待约定", false),
                new TimelineStep("交易完成", "待完成", false)
        ));
        orderMapper.insert(order);
        // 下单时二次存档快照，并异步观察订单风险
        moderationService.captureSnapshot(product, "order");
        monitorService.observeOrderAsync(order, "created");
        recordOrderEvent(userId, product);
        return order;
    }

    public Order createFromAgent(String userId, Product product, int price, String method,
                                 String location, String note) {
        Order order = new Order();
        order.setId(Ids.of("o"));
        order.setProductId(product.getId());
        order.setBuyerId(userId);
        order.setSellerId(product.getSellerId());
        order.setPrice(price);
        order.setStatus("待确认");
        order.setCreatedAt(LocalDateTime.now());
        order.setMethod(method == null || method.isBlank() ? "校内面交" : method);
        order.setLocation(location == null ? "校内公共区域" : location);
        order.setNote(note == null ? "" : note);
        order.setReviewed(false);
        order.setDisputed(false);
        String now = TimeLabels.mdhm(order.getCreatedAt());
        order.setTimeline(List.of(
                new TimelineStep("小谦议价成交", TimeLabels.hhmm(), true),
                new TimelineStep("订单已创建", now, true),
                new TimelineStep("卖家确认", "等待卖家确认", false),
                new TimelineStep("约定面交", "待约定", false)
        ));
        orderMapper.insert(order);
        moderationService.captureSnapshot(product, "order");
        monitorService.observeOrderAsync(order, "created");
        recordOrderEvent(userId, product);
        return order;
    }

    /** 下单是最强的需求信号：进入画像事件并触发异步重推理 */
    private void recordOrderEvent(String userId, Product product) {
        userEventService.recordDomain(userId, UserEventService.ORDER, "product", product.getId(),
                product.getTitle(), "¥" + product.getPrice());
        profileAgentService.notifyActivity(userId, UserEventService.ORDER);
    }

    public Order get(String userId, String id) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!order.getBuyerId().equals(userId) && !order.getSellerId().equals(userId)) {
            User user = userId == null ? null : userMapper.selectById(userId);
            if (user == null || !"admin".equals(user.getRole())) {
                throw BizException.forbidden("无权查看该订单");
            }
        }
        return order;
    }

    public List<Order> list(String userId, String side) {
        var query = Wrappers.<Order>lambdaQuery().orderByDesc(Order::getCreatedAt);
        if ("sell".equalsIgnoreCase(side)) {
            query.eq(Order::getSellerId, userId);
        } else if ("buy".equalsIgnoreCase(side)) {
            query.eq(Order::getBuyerId, userId);
        } else {
            query.and(q -> q.eq(Order::getBuyerId, userId).or().eq(Order::getSellerId, userId));
        }
        return orderMapper.selectList(query);
    }

    public List<Order> all() {
        return orderMapper.selectList(Wrappers.<Order>lambdaQuery().orderByDesc(Order::getCreatedAt));
    }

    public Order advance(String userId, String id, boolean admin) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!admin && !order.getBuyerId().equals(userId) && !order.getSellerId().equals(userId)) {
            throw BizException.forbidden("无权操作该订单");
        }
        List<TimelineStep> timeline = order.getTimeline();
        String now = TimeLabels.mdhm(LocalDateTime.now());
        if ("待确认".equals(order.getStatus())) {
            order.setStatus("交易中");
            if (timeline != null && timeline.size() >= 4) {
                timeline.get(1).setTime(now);
                timeline.get(1).setDone(true);
                timeline.get(2).setDone(true);
                timeline.get(2).setTime(order.getMethod() + " · " + order.getLocation());
            }
        } else if ("交易中".equals(order.getStatus())) {
            order.setStatus("已完成");
            if (timeline != null && timeline.size() >= 4) {
                timeline.get(2).setDone(true);
                timeline.get(2).setTime(now);
                timeline.get(3).setDone(true);
                timeline.get(3).setTime(now);
            }
            Product product = productMapper.selectById(order.getProductId());
            if (product != null) {
                product.setStatus("sold");
                productMapper.updateById(product);
            }
            User seller = userMapper.selectById(order.getSellerId());
            if (seller != null) {
                seller.setSold((seller.getSold() == null ? 0 : seller.getSold()) + 1);
                seller.setCredit((seller.getCredit() == null ? 90 : seller.getCredit()) + 8);
                userMapper.updateById(seller);
            }
        } else {
            throw BizException.conflict(40901, "当前订单状态不可推进");
        }
        order.setTimeline(timeline);
        orderMapper.updateById(order);
        monitorService.observeOrderAsync(order, "advance");
        return order;
    }

    public Order cancel(String userId, String id, boolean admin) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!admin && !order.getBuyerId().equals(userId) && !order.getSellerId().equals(userId)) {
            throw BizException.forbidden("无权操作该订单");
        }
        if (!"待确认".equals(order.getStatus())) {
            throw BizException.conflict(40901, "只有待确认订单可以取消");
        }
        order.setStatus("已取消");
        List<TimelineStep> timeline = order.getTimeline();
        if (timeline != null && timeline.size() >= 4) {
            timeline.get(2).setTime("已取消");
            timeline.get(3).setTime("已取消");
        }
        order.setTimeline(timeline);
        orderMapper.updateById(order);
        monitorService.observeOrderAsync(order, "cancel");
        return order;
    }

    public Order dispute(String userId, String id) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!order.getBuyerId().equals(userId) && !order.getSellerId().equals(userId)) {
            User user = userId == null ? null : userMapper.selectById(userId);
            if (user == null || !"admin".equals(user.getRole())) {
                throw BizException.forbidden("无权操作该订单");
            }
        }
        order.setDisputed(true);
        orderMapper.updateById(order);
        monitorService.observeOrderAsync(order, "dispute");
        return order;
    }
}
