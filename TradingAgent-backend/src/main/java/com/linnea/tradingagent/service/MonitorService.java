package com.linnea.tradingagent.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.dto.AiRiskAssessment;
import com.linnea.tradingagent.dto.PostMedia;
import com.linnea.tradingagent.entity.AgentLane;
import com.linnea.tradingagent.entity.AgentLaneMessage;
import com.linnea.tradingagent.entity.AgentTask;
import com.linnea.tradingagent.entity.Conversation;
import com.linnea.tradingagent.entity.MessageEntity;
import com.linnea.tradingagent.entity.MonitorAlert;
import com.linnea.tradingagent.entity.Order;
import com.linnea.tradingagent.entity.Post;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.mapper.ConversationMapper;
import com.linnea.tradingagent.mapper.MessageMapper;
import com.linnea.tradingagent.mapper.MonitorAlertMapper;
import com.linnea.tradingagent.mapper.OrderMapper;
import com.linnea.tradingagent.mapper.PostMapper;
import com.linnea.tradingagent.mapper.ProductMapper;

/**
 * 监控 Agent（异步观察者）：消费内容 / 议价 / 订单等行为事件，做跨信号归因，
 * 只写状态标签、证据与建议，不阻断发布、不发起对话、不打扰用户。
 */
@Service
public class MonitorService {

    private static final Logger log = LoggerFactory.getLogger(MonitorService.class);

    private static final Pattern CONTACT_HINT = Pattern.compile("微信|加v|扫码|转账|私下|红包|代付|qq|vx|定金|先付");
    private static final Pattern PHONE = Pattern.compile("1[3-9]\\d{9}");
    private static final Pattern PRICE_BAIT = Pattern.compile("急出|秒杀|定金|先到先得|低价出|捡漏|急用钱");

    private final PostMapper postMapper;
    private final ProductMapper productMapper;
    private final OrderMapper orderMapper;
    private final MessageMapper messageMapper;
    private final ConversationMapper conversationMapper;
    private final MonitorAlertMapper alertMapper;
    private final ModerationService moderationService;
    private final AiService aiService;

    public MonitorService(PostMapper postMapper, ProductMapper productMapper, OrderMapper orderMapper,
                          MessageMapper messageMapper, ConversationMapper conversationMapper,
                          MonitorAlertMapper alertMapper, ModerationService moderationService,
                          AiService aiService) {
        this.postMapper = postMapper;
        this.productMapper = productMapper;
        this.orderMapper = orderMapper;
        this.messageMapper = messageMapper;
        this.conversationMapper = conversationMapper;
        this.alertMapper = alertMapper;
        this.moderationService = moderationService;
        this.aiService = aiService;
    }

    /* ---------------------------------------------------------------- 广场内容 */

    /** 同步写入快速规则标签（不调用模型，保证发布响应不被阻塞） */
    public Post observePost(Post post) {
        List<String> flags = contentSignals(post);
        boolean watch = !flags.isEmpty();
        post.setMonitorStatus(watch ? "watch" : "normal");
        post.setMonitorNote(watch ? String.join("；", flags) : "内容与媒体均正常，监控 Agent 持续观察中");
        postMapper.updateById(post);
        return post;
    }

    /** 异步深度观察：规则 + LLM 归因，写入风险观察队列 */
    @Async("monitorExecutor")
    public void observePostAsync(Post post) {
        try {
            Post fresh = postMapper.selectById(post.getId());
            if (fresh == null) {
                return;
            }
            List<String> signals = contentSignals(fresh);
            Outcome outcome = evaluate("content", fresh.getTitle(),
                    fresh.getTitle() + " " + (fresh.getBody() == null ? "" : fresh.getBody()),
                    signals, alertFeedbackExamples("content"));
            fresh.setMonitorStatus(outcome.riskLabel());
            fresh.setMonitorNote(truncate(outcome.summary(), 240));
            postMapper.updateById(fresh);
            if (isRisk(outcome.riskLabel())) {
                upsertAlert("content", outcome, "post", fresh.getId(), fresh.getUserId(),
                        fresh.getTitle() == null ? "广场内容" : fresh.getTitle());
            }
        } catch (Exception ex) {
            log.warn("监控 Agent 观察帖子失败 post={}：{}", post.getId(), ex.getMessage());
        }
    }

    private List<String> contentSignals(Post post) {
        List<String> flags = new ArrayList<>();
        List<PostMedia> media = post.getMedia() == null ? List.of() : post.getMedia();
        if (media.size() >= 8) {
            flags.add("媒体数量较多（" + media.size() + " 项），注意加载与内容质量");
        }
        String text = (post.getTitle() == null ? "" : post.getTitle()) + " "
                + (post.getBody() == null ? "" : post.getBody());
        Matcher contact = CONTACT_HINT.matcher(compact(text));
        if (contact.find()) {
            flags.add("文案出现站外引流词「" + contact.group() + "」，建议人工复核");
        }
        Matcher phone = PHONE.matcher(text);
        if (phone.find()) {
            flags.add("疑似包含手机号 " + maskPhone(phone.group()));
        }
        Long recent = postMapper.selectCount(Wrappers.<Post>lambdaQuery()
                .eq(Post::getUserId, post.getUserId())
                .ge(Post::getCreatedAt, LocalDateTime.now().minusMinutes(10)));
        if (recent != null && recent >= 3) {
            flags.add("10 分钟内高频发布 " + recent + " 条");
        }
        return flags;
    }

    /* ---------------------------------------------------------------- 商品挂售 */

    /** 商品发布 / 修改后的异步观察：价格偏离、引流词、内容漂移 */
    @Async("monitorExecutor")
    public void observeListingAsync(Product product, String event, List<String> drift) {
        try {
            if (product == null || product.getId() == null) {
                return;
            }
            List<String> signals = new ArrayList<>();
            String text = (product.getTitle() == null ? "" : product.getTitle()) + " "
                    + (product.getDescription() == null ? "" : product.getDescription());
            String compactText = compact(text);
            Matcher contact = CONTACT_HINT.matcher(compactText);
            if (contact.find()) {
                signals.add("商品文案出现站外引流词「" + contact.group() + "」");
            }
            Matcher phone = PHONE.matcher(text);
            if (phone.find()) {
                signals.add("商品文案包含手机号 " + maskPhone(phone.group()));
            }
            Integer median = categoryMedianPrice(product.getCategory(), product.getId());
            if (median != null && median > 0 && product.getPrice() != null) {
                double ratio = product.getPrice() * 1.0 / median;
                if (ratio < 0.5) {
                    boolean bait = PRICE_BAIT.matcher(compactText).find();
                    signals.add("价格 ¥" + product.getPrice() + " 显著低于同类中位数 ¥" + median
                            + "（约为 " + Math.round(ratio * 100) + "%）" + (bait ? "，且文案含急出/定金类词" : ""));
                }
            }
            if (drift != null && !drift.isEmpty()) {
                signals.add("发布后内容与快照不一致：" + String.join("；", drift));
            }
            Long recent = productMapper.selectCount(Wrappers.<Product>lambdaQuery()
                    .eq(Product::getSellerId, product.getSellerId())
                    .ge(Product::getCreatedAt, LocalDateTime.now().minusMinutes(10)));
            if (recent != null && recent >= 3) {
                signals.add("卖家 10 分钟内高频发布 " + recent + " 件商品");
            }
            if (signals.isEmpty() && !"update".equals(event)) {
                return;
            }
            Outcome outcome = evaluate("listing", product.getTitle(), text, signals,
                    alertFeedbackExamples("listing"));
            if (isRisk(outcome.riskLabel())) {
                upsertAlert("listing", outcome, "product", product.getId(), product.getSellerId(),
                        product.getTitle() == null ? "商品 " + product.getId() : product.getTitle());
            }
        } catch (Exception ex) {
            log.warn("监控 Agent 观察商品失败 product={}：{}", product == null ? "" : product.getId(), ex.getMessage());
        }
    }

    private Integer categoryMedianPrice(String category, String excludeId) {
        if (category == null || category.isBlank()) {
            return null;
        }
        List<Product> peers = productMapper.selectList(Wrappers.<Product>lambdaQuery()
                .eq(Product::getCategory, category)
                .eq(Product::getStatus, "on"));
        List<Integer> prices = new ArrayList<>();
        for (Product peer : peers) {
            if (peer.getId() != null && peer.getId().equals(excludeId)) {
                continue;
            }
            if (peer.getPrice() != null && peer.getPrice() > 0) {
                prices.add(peer.getPrice());
            }
        }
        if (prices.size() < 5) {
            return null;
        }
        prices.sort(Comparator.naturalOrder());
        return prices.get(prices.size() / 2);
    }

    /* ---------------------------------------------------------------- 议价过程 */

    /** 同步计算的议价异常信号：让步过大 / 报价不降反升；用于任务健康度徽章 */
    public String concessionSignal(Integer prevPrice, Integer newPrice) {
        if (prevPrice == null || newPrice == null || prevPrice <= 0) {
            return null;
        }
        if (newPrice > prevPrice) {
            return "卖家报价不降反升（¥" + prevPrice + " → ¥" + newPrice + "）";
        }
        double pct = (prevPrice - newPrice) * 100.0 / prevPrice;
        if (pct >= 15) {
            return "单轮让步 " + Math.round(pct) + "%（¥" + prevPrice + " → ¥" + newPrice + "）";
        }
        return null;
    }

    /** 议价每轮变化异步归因：识别让步异常、报价回撤、合规拦截等模式 */
    @Async("monitorExecutor")
    public void observeNegotiationAsync(String taskId, String taskTitle, String userId, Integer budget,
                                        String laneId, String sellerId, String productId, int round,
                                        Integer prevPrice, Integer newPrice, String status, int maxRounds) {
        try {
            List<String> signals = new ArrayList<>();
            String signal = concessionSignal(prevPrice, newPrice);
            if (signal != null) {
                signals.add(signal);
            }
            if ("blocked".equals(status)) {
                signals.add("议价对话触发合规拦截，已终止该路");
            }
            if (signals.isEmpty()) {
                return;
            }
            String content = "任务「" + (taskTitle == null ? taskId : taskTitle) + "」预算 ¥" + budget
                    + "，第 " + round + " 轮，报价 " + (prevPrice == null ? "-" : "¥" + prevPrice)
                    + " → " + (newPrice == null ? "-" : "¥" + newPrice)
                    + "，状态 " + status + "（上限 " + maxRounds + " 轮），路 " + laneId + "，商品 " + productId;
            Outcome outcome = evaluate("negotiation", taskTitle == null ? "议价任务" : taskTitle,
                    content, signals, alertFeedbackExamples("negotiation"));
            if ("blocked".equals(status) && !"high".equals(outcome.riskLabel())) {
                outcome = new Outcome("high", outcome.summary(), outcome.evidence(),
                        outcome.suggestion(), Math.max(outcome.confidence(), 0.9));
            }
            if (isRisk(outcome.riskLabel())) {
                upsertAlert("negotiation", outcome, "task", taskId, userId,
                        "议价异常 · " + (taskTitle == null ? taskId : taskTitle));
            }
        } catch (Exception ex) {
            log.warn("监控 Agent 观察议价失败 task={}：{}", taskId, ex.getMessage());
        }
    }

    /* ---------------------------------------------------------------- 订单与纠纷 */

    /** 订单创建 / 推进 / 取消 / 纠纷时异步观察：快照漂移、纠纷状态、频繁取消 */
    @Async("monitorExecutor")
    public void observeOrderAsync(Order order, String event) {
        try {
            if (order == null || order.getId() == null) {
                return;
            }
            List<String> signals = new ArrayList<>();
            List<String> drift = moderationService.driftFields(order.getProductId());
            if (!drift.isEmpty()) {
                signals.add("下单后商品内容与发布快照不一致：" + String.join("；", drift));
            }
            boolean disputed = Boolean.TRUE.equals(order.getDisputed()) || "dispute".equals(event);
            if (disputed) {
                signals.add("订单已进入纠纷状态");
            }
            if ("cancel".equals(event)) {
                Long cancels = orderMapper.selectCount(Wrappers.<Order>lambdaQuery()
                        .eq(Order::getBuyerId, order.getBuyerId())
                        .eq(Order::getStatus, "已取消")
                        .ge(Order::getCreatedAt, LocalDateTime.now().minusHours(24)));
                if (cancels != null && cancels >= 2) {
                    signals.add("买家近 24 小时取消订单 " + cancels + " 次");
                }
            }
            if (signals.isEmpty()) {
                return;
            }
            String content = "订单 " + order.getId() + "，商品 " + order.getProductId()
                    + "，成交价 ¥" + order.getPrice() + "，状态 " + order.getStatus()
                    + "，方式 " + order.getMethod() + " · " + order.getLocation();
            Outcome outcome = evaluate("dispute", "订单 " + order.getId(), content, signals,
                    alertFeedbackExamples("dispute"));
            if (disputed && !"high".equals(outcome.riskLabel())) {
                outcome = new Outcome("high", outcome.summary(), outcome.evidence(),
                        outcome.suggestion(), Math.max(outcome.confidence(), 0.9));
            }
            if (isRisk(outcome.riskLabel())) {
                upsertAlert("dispute", outcome, "order", order.getId(), order.getSellerId(),
                        "交易风险 · 订单 " + order.getId());
            }
        } catch (Exception ex) {
            log.warn("监控 Agent 观察订单失败 order={}：{}", order == null ? "" : order.getId(), ex.getMessage());
        }
    }

    /* ---------------------------------------------------------------- 私聊对话 */

    /** 私聊消息命中合规提示后异步观察：多次引流会升级为关注项 */
    @Async("monitorExecutor")
    public void observeChatAsync(Conversation conversation, String senderId, String text) {
        try {
            if (conversation == null || text == null || text.isBlank()) {
                return;
            }
            List<String> signals = new ArrayList<>();
            if (CONTACT_HINT.matcher(compact(text)).find()) {
                signals.add("消息出现站外引流词");
            }
            Matcher phone = PHONE.matcher(text);
            if (phone.find()) {
                signals.add("消息包含手机号 " + maskPhone(phone.group()));
            }
            List<MessageEntity> recentMessages = messageMapper.selectList(
                    Wrappers.<MessageEntity>lambdaQuery()
                            .eq(MessageEntity::getConversationId, conversation.getId())
                            .orderByDesc(MessageEntity::getId)
                            .last("limit 20"));
            long hits = recentMessages.stream()
                    .map(MessageEntity::getText)
                    .filter(value -> value != null && CONTACT_HINT.matcher(compact(value)).find())
                    .count();
            if (hits >= 2) {
                signals.add("近期对话中 " + hits + " 次出现站外引流词");
            }
            if (signals.isEmpty()) {
                return;
            }
            Outcome outcome = evaluate("chat", "会话 " + conversation.getId(), text, signals,
                    alertFeedbackExamples("chat"));
            if (isRisk(outcome.riskLabel())) {
                upsertAlert("chat", outcome, "conversation", conversation.getId(), senderId,
                        "私聊风险 · 会话 " + conversation.getId());
            }
        } catch (Exception ex) {
            log.warn("监控 Agent 观察私聊失败 conversation={}：{}",
                    conversation == null ? "" : conversation.getId(), ex.getMessage());
        }
    }

    /* ---------------------------------------------------------------- 健康度画像 */

    /** 任务健康度：卖家指标（响应时长 / 30 天成交 / 纠纷）全部实时计算，不再是占位值 */
    public Map<String, Object> buildHealth(AgentTask task) {
        List<AgentLane> lanes = task.getLanes() == null ? List.of() : task.getLanes();
        List<MonitorAlert> relevantAlerts = relevantAlerts(task, lanes);
        List<Map<String, Object>> laneItems = new ArrayList<>();
        Map<String, Map<String, Object>> sellerItems = new LinkedHashMap<>();
        List<String> disputeReasons = new ArrayList<>();
        int riskScore = 0;
        boolean highAlert = false;

        for (AgentLane lane : lanes) {
            List<Map<String, String>> flags = new ArrayList<>();
            int rounds = lane.getRounds() == null ? 0 : lane.getRounds();
            int maxRounds = lane.getMaxRounds() == null ? 8 : lane.getMaxRounds();
            if ("running".equals(lane.getStatus()) && rounds >= maxRounds - 2) {
                flags.add(flag("ROUND_LIMIT", "warn", "轮次接近上限（" + rounds + "/" + maxRounds + "）"));
            }
            if ("blocked".equals(lane.getStatus())) {
                flags.add(flag("COMPLIANCE_BLOCK", "warn", "聊天触发合规拦截，该路已终止"));
                disputeReasons.add("存在合规拦截的议价路");
                riskScore += 2;
            }
            String concession = detectConcession(lane);
            if (concession != null) {
                flags.add(flag("CONCESSION_ABNORMAL", "warn", concession));
                disputeReasons.add(concession);
                riskScore += 1;
            }
            List<String> drift = moderationService.driftFields(lane.getProductId());
            if (!drift.isEmpty()) {
                flags.add(flag("SNAPSHOT_MISMATCH", "warn", "商品与快照不一致：" + String.join("；", drift)));
                disputeReasons.add("商品内容与发布快照不一致");
                riskScore += 2;
            }
            Map<String, Object> laneItem = new LinkedHashMap<>();
            laneItem.put("laneId", lane.getId());
            laneItem.put("sellerId", lane.getSellerId());
            laneItem.put("status", lane.getStatus());
            laneItem.put("flags", flags);
            laneItems.add(laneItem);

            String sellerId = lane.getSellerId();
            if (sellerId != null && !sellerItems.containsKey(sellerId)) {
                Double responseMinutes = avgResponseMinutes(sellerId);
                long deals30d = countDeals30d(sellerId);
                long disputes30d = countDisputes30d(sellerId);
                boolean blocked = "blocked".equals(lane.getStatus());
                boolean sellerAlert = relevantAlerts.stream().anyMatch(a ->
                        "high".equals(a.getRiskLabel()) && (sellerId.equals(a.getUserId())
                                || ("product".equals(a.getTargetType()) && lane.getProductId().equals(a.getTargetId()))));
                Map<String, Object> seller = new LinkedHashMap<>();
                seller.put("sellerId", sellerId);
                seller.put("responseMinutes", responseMinutes == null ? 0 : responseMinutes);
                seller.put("responseMeasured", responseMinutes != null);
                seller.put("deals30d", deals30d);
                seller.put("disputes30d", disputes30d);
                seller.put("warning", blocked || disputes30d > 0 || sellerAlert);
                if (disputes30d > 0) {
                    seller.put("warningReason", "近 30 天有 " + disputes30d + " 笔纠纷订单");
                    disputeReasons.add("卖家 " + sellerId + " 近 30 天有 " + disputes30d + " 笔纠纷订单");
                    riskScore += 1;
                } else if (blocked) {
                    seller.put("warningReason", "议价触发合规拦截");
                } else if (responseMinutes != null && responseMinutes > 30) {
                    seller.put("warning", true);
                    seller.put("warningReason", "平均响应 " + responseMinutes + " 分钟，偏慢");
                }
                sellerItems.put(sellerId, seller);
            }
        }

        if (task.getModeration() != null
                && task.getModeration().stream().anyMatch(f -> "block".equals(f.getVerdict()))) {
            disputeReasons.add("审核 Agent 已记录拦截项");
            riskScore += 1;
        }
        for (MonitorAlert alert : relevantAlerts) {
            if ("high".equals(alert.getRiskLabel())) {
                highAlert = true;
                disputeReasons.add("监控高风险：" + alert.getSummary());
                riskScore += 2;
            } else {
                disputeReasons.add("监控关注：" + alert.getSummary());
                riskScore += 1;
            }
        }
        String risk = highAlert || riskScore >= 3 ? "high" : riskScore >= 1 ? "medium" : "low";

        List<Map<String, Object>> alertItems = new ArrayList<>();
        for (MonitorAlert alert : relevantAlerts) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", alert.getId());
            item.put("alertType", alert.getAlertType());
            item.put("riskLabel", alert.getRiskLabel());
            item.put("summary", alert.getSummary());
            item.put("suggestion", alert.getSuggestion());
            item.put("createdAt", alert.getCreatedAt());
            alertItems.add(item);
        }

        Map<String, Object> dispute = new LinkedHashMap<>();
        dispute.put("risk", risk);
        dispute.put("reasons", disputeReasons.stream().distinct().toList());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("taskId", task.getId());
        data.put("updatedAt", task.getUpdatedAt());
        data.put("lanes", laneItems);
        data.put("sellers", new ArrayList<>(sellerItems.values()));
        data.put("dispute", dispute);
        data.put("alerts", alertItems);
        return data;
    }

    private List<MonitorAlert> relevantAlerts(AgentTask task, List<AgentLane> lanes) {
        List<MonitorAlert> open = alertMapper.selectList(Wrappers.<MonitorAlert>lambdaQuery()
                .eq(MonitorAlert::getStatus, "open")
                .orderByDesc(MonitorAlert::getCreatedAt)
                .last("limit 100"));
        List<String> productIds = lanes.stream().map(AgentLane::getProductId).filter(id -> id != null).toList();
        List<MonitorAlert> result = new ArrayList<>();
        for (MonitorAlert alert : open) {
            boolean hit = false;
            if (("task".equals(alert.getTargetType()) && task.getId().equals(alert.getTargetId()))
                    || ("order".equals(alert.getTargetType()) && task.getOrderId() != null
                    && task.getOrderId().equals(alert.getTargetId()))) {
                hit = true;
            } else if ("product".equals(alert.getTargetType()) && productIds.contains(alert.getTargetId())) {
                hit = true;
            }
            if (hit) {
                result.add(alert);
            }
        }
        return result;
    }

    private Map<String, String> flag(String code, String level, String message) {
        Map<String, String> flag = new LinkedHashMap<>();
        flag.put("code", code);
        flag.put("level", level);
        flag.put("message", message);
        return flag;
    }

    private String detectConcession(AgentLane lane) {
        if (lane.getMessages() == null || lane.getMessages().isEmpty()) {
            return null;
        }
        Integer prev = null;
        for (AgentLaneMessage message : lane.getMessages()) {
            if (message == null || !"seller".equals(message.getSender())) {
                continue;
            }
            Integer price = message.getPrice();
            if (price == null || price <= 0) {
                continue;
            }
            String signal = concessionSignal(prev, price);
            if (signal != null && signal.startsWith("单轮让步")) {
                return signal;
            }
            prev = price;
        }
        return null;
    }

    private Double avgResponseMinutes(String sellerId) {
        List<Conversation> conversations = conversationMapper.selectList(
                Wrappers.<Conversation>lambdaQuery()
                        .eq(Conversation::getPeerId, sellerId)
                        .orderByDesc(Conversation::getUpdatedAt)
                        .last("limit 20"));
        long totalSeconds = 0;
        int samples = 0;
        for (Conversation conversation : conversations) {
            List<MessageEntity> messages = messageMapper.selectList(
                    Wrappers.<MessageEntity>lambdaQuery()
                            .eq(MessageEntity::getConversationId, conversation.getId())
                            .orderByAsc(MessageEntity::getId)
                            .last("limit 60"));
            MessageEntity lastBuyer = null;
            for (MessageEntity message : messages) {
                if ("me".equals(message.getSender())) {
                    lastBuyer = message;
                } else if ("peer".equals(message.getSender()) && lastBuyer != null
                        && message.getCreatedAt() != null && lastBuyer.getCreatedAt() != null) {
                    long seconds = Duration.between(lastBuyer.getCreatedAt(), message.getCreatedAt()).getSeconds();
                    if (seconds >= 0 && seconds <= 24 * 3600) {
                        totalSeconds += seconds;
                        samples++;
                    }
                    lastBuyer = null;
                }
            }
        }
        if (samples == 0) {
            return null;
        }
        return Math.round(totalSeconds * 10.0 / samples / 60.0) / 10.0;
    }

    private long countDeals30d(String sellerId) {
        Long count = orderMapper.selectCount(Wrappers.<Order>lambdaQuery()
                .eq(Order::getSellerId, sellerId)
                .eq(Order::getStatus, "已完成")
                .ge(Order::getCreatedAt, LocalDateTime.now().minusDays(30)));
        return count == null ? 0 : count;
    }

    private long countDisputes30d(String sellerId) {
        Long count = orderMapper.selectCount(Wrappers.<Order>lambdaQuery()
                .eq(Order::getSellerId, sellerId)
                .eq(Order::getDisputed, true)
                .ge(Order::getCreatedAt, LocalDateTime.now().minusDays(30)));
        return count == null ? 0 : count;
    }

    /* ---------------------------------------------------------------- 风险队列与反馈 */

    public Map<String, Object> alerts(String status, String type, int limit) {
        var query = Wrappers.<MonitorAlert>lambdaQuery().orderByDesc(MonitorAlert::getCreatedAt);
        if (status != null && !status.isBlank() && !"all".equals(status)) {
            query.eq(MonitorAlert::getStatus, status);
        }
        if (type != null && !type.isBlank() && !"all".equals(type)) {
            query.eq(MonitorAlert::getAlertType, type);
        }
        query.last("limit " + Math.max(1, Math.min(limit, 100)));
        List<MonitorAlert> rows = alertMapper.selectList(query);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", rows);
        data.put("total", rows.size());
        return data;
    }

    /** 人工反馈回流：confirmed 确认风险 / false_positive 判定误报；帖子误报会自动摘除关注标签 */
    public MonitorAlert feedback(String alertId, String disposition, String userId) {
        if (!List.of("confirmed", "false_positive").contains(disposition)) {
            throw BizException.badRequest("反馈结果只能是 confirmed 或 false_positive");
        }
        MonitorAlert alert = alertMapper.selectById(alertId);
        if (alert == null) {
            throw BizException.notFound("风险观察记录不存在");
        }
        alert.setDisposition(disposition);
        alert.setStatus("false_positive".equals(disposition) ? "dismissed" : "confirmed");
        alert.setHandledBy(userId);
        alert.setHandledAt(LocalDateTime.now());
        alertMapper.updateById(alert);

        if ("post".equals(alert.getTargetType())) {
            Post post = postMapper.selectById(alert.getTargetId());
            if (post != null) {
                if ("false_positive".equals(disposition)) {
                    post.setMonitorStatus("normal");
                    post.setMonitorNote("人工复核判定为误报，已恢复正常观察");
                } else {
                    post.setMonitorStatus("watch");
                    post.setMonitorNote("人工复核确认关注 · " + truncate(alert.getSummary(), 160));
                }
                postMapper.updateById(post);
            }
        }
        return alert;
    }

    private List<String> alertFeedbackExamples(String alertType) {
        List<MonitorAlert> rows = alertMapper.selectList(Wrappers.<MonitorAlert>lambdaQuery()
                .eq(MonitorAlert::getAlertType, alertType)
                .isNotNull(MonitorAlert::getDisposition)
                .orderByDesc(MonitorAlert::getHandledAt)
                .last("limit 5"));
        List<String> examples = new ArrayList<>();
        for (MonitorAlert row : rows) {
            String outcome = "confirmed".equals(row.getDisposition()) ? "人工确认风险" : "人工判定为误报";
            examples.add(row.getTitle() + " → " + outcome + "（" + truncate(row.getSummary(), 50) + "）");
        }
        return examples;
    }

    /* ---------------------------------------------------------------- 评估与落库 */

    private Outcome evaluate(String kind, String title, String content, List<String> signals,
                             List<String> feedbackExamples) {
        AiRiskAssessment ai = aiService.assessRisk(kind, title, content, signals, feedbackExamples);
        if (ai == null) {
            return fallbackOutcome(kind, signals);
        }
        String label = ai.getRiskLabel() == null ? "" : ai.getRiskLabel().toLowerCase(Locale.ROOT);
        if (!List.of("normal", "watch", "high").contains(label)) {
            label = signals.isEmpty() ? "normal" : "watch";
        }
        double confidence = ai.getConfidence() == null ? 0.7 : Math.max(0, Math.min(1, ai.getConfidence()));
        if ("high".equals(label) && confidence < 0.6) {
            label = "watch";
        }
        List<String> evidence = new ArrayList<>();
        if (ai.getEvidence() != null) {
            for (String item : ai.getEvidence()) {
                if (item != null && !item.isBlank() && !evidence.contains(item)) {
                    evidence.add(truncate(item, 160));
                }
            }
        }
        if (evidence.isEmpty()) {
            evidence.addAll(signals);
        }
        String summary = ai.getSummary() == null || ai.getSummary().isBlank()
                ? fallbackOutcome(kind, signals).summary() : truncate(ai.getSummary(), 400);
        String suggestion = ai.getSuggestion() == null || ai.getSuggestion().isBlank()
                ? fallbackSuggestion(kind) : truncate(ai.getSuggestion(), 200);
        if (label.equals("normal") && signals.isEmpty()) {
            evidence = List.of();
        }
        return new Outcome(label, summary, capEvidence(evidence), suggestion, confidence);
    }

    private Outcome fallbackOutcome(String kind, List<String> signals) {
        if (signals == null || signals.isEmpty()) {
            return new Outcome("normal", "未发现异常信号，持续观察中", List.of(), null, 0.5);
        }
        return new Outcome("watch", String.join("；", signals), capEvidence(new ArrayList<>(signals)),
                fallbackSuggestion(kind), 0.6);
    }

    private String fallbackSuggestion(String kind) {
        return switch (kind) {
            case "content" -> "建议运营复核文案与发布者近期行为";
            case "listing" -> "建议运营复核价格与描述，提醒卖家补充实拍凭证";
            case "negotiation" -> "建议买家优先校内面交验货，不接受临时改价或站外转账";
            case "dispute" -> "建议运营核对快照与聊天记录后再处理纠纷";
            case "chat" -> "建议在会话中提示用户使用平台内交易";
            default -> "建议人工复核";
        };
    }

    private List<String> capEvidence(List<String> evidence) {
        return evidence.size() <= 6 ? evidence : new ArrayList<>(evidence.subList(0, 6));
    }

    private void upsertAlert(String alertType, Outcome outcome, String targetType, String targetId,
                             String userId, String title) {
        List<MonitorAlert> existing = alertMapper.selectList(Wrappers.<MonitorAlert>lambdaQuery()
                .eq(MonitorAlert::getAlertType, alertType)
                .eq(MonitorAlert::getTargetType, targetType)
                .eq(MonitorAlert::getTargetId, targetId)
                .eq(MonitorAlert::getStatus, "open")
                .orderByDesc(MonitorAlert::getCreatedAt)
                .last("limit 1"));
        MonitorAlert alert = existing.isEmpty() ? new MonitorAlert() : existing.get(0);
        boolean create = alert.getId() == null;
        if (create) {
            alert.setId(Ids.of("ma"));
            alert.setCreatedAt(LocalDateTime.now());
            alert.setStatus("open");
        }
        alert.setAlertType(alertType);
        alert.setRiskLabel(outcome.riskLabel());
        alert.setTargetType(targetType);
        alert.setTargetId(targetId);
        alert.setUserId(userId);
        alert.setTitle(truncate(title == null ? targetType + " " + targetId : title, 120));
        alert.setSummary(truncate(outcome.summary(), 500));
        alert.setEvidence(outcome.evidence());
        alert.setSuggestion(truncate(outcome.suggestion(), 200));
        alert.setConfidence(outcome.confidence());
        if (create) {
            alertMapper.insert(alert);
        } else {
            alertMapper.updateById(alert);
        }
    }

    private boolean isRisk(String label) {
        return "watch".equals(label) || "high".equals(label);
    }

    private String compact(String text) {
        if (text == null) {
            return "";
        }
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\u200B\\u200C\\u200D\\uFEFF\\-_.·,，。!！?？、;；:：'\"“”‘’()（）\\[\\]【】]+", "");
    }

    private String maskPhone(String phone) {
        return phone.length() >= 7 ? phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4) : phone;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private record Outcome(String riskLabel, String summary, List<String> evidence,
                           String suggestion, double confidence) {
    }
}
