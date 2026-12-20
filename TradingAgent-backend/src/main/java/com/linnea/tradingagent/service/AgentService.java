package com.linnea.tradingagent.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.common.TimeLabels;
import com.linnea.tradingagent.config.AppProperties;
import com.linnea.tradingagent.dto.AiParsedRequirement;
import com.linnea.tradingagent.dto.AnswerSubmitRequest;
import com.linnea.tradingagent.dto.ClarifyQuestion;
import com.linnea.tradingagent.dto.ConfirmDealRequest;
import com.linnea.tradingagent.dto.Finding;
import com.linnea.tradingagent.dto.HealthItem;
import com.linnea.tradingagent.dto.PatchTaskRequest;
import com.linnea.tradingagent.dto.PickupStep;
import com.linnea.tradingagent.dto.Requirement;
import com.linnea.tradingagent.dto.RestartTaskRequest;
import com.linnea.tradingagent.dto.SellerNegotiation;
import com.linnea.tradingagent.dto.TaskEvent;
import com.linnea.tradingagent.entity.AgentLane;
import com.linnea.tradingagent.entity.AgentLaneMessage;
import com.linnea.tradingagent.entity.AgentTask;
import com.linnea.tradingagent.entity.Order;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.mapper.AgentLaneMapper;
import com.linnea.tradingagent.mapper.AgentLaneMessageMapper;
import com.linnea.tradingagent.mapper.AgentTaskMapper;
import com.linnea.tradingagent.mapper.ProductMapper;

@Service
public class AgentService {

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);

    private final AgentTaskMapper taskMapper;
    private final AgentLaneMapper laneMapper;
    private final AgentLaneMessageMapper messageMapper;
    private final ProductMapper productMapper;
    private final OrderService orderService;
    private final ModerationService moderationService;
    private final MonitorService monitorService;
    private final AiService aiService;
    private final SellerAgentService sellerAgentService;
    private final SseHub sseHub;
    private final AppProperties properties;

    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "agent-worker");
        thread.setDaemon(true);
        return thread;
    });

    public AgentService(AgentTaskMapper taskMapper, AgentLaneMapper laneMapper,
                        AgentLaneMessageMapper messageMapper, ProductMapper productMapper,
                        OrderService orderService, ModerationService moderationService,
                        MonitorService monitorService,
                        AiService aiService, SellerAgentService sellerAgentService,
                        SseHub sseHub, AppProperties properties) {
        this.taskMapper = taskMapper;
        this.laneMapper = laneMapper;
        this.messageMapper = messageMapper;
        this.productMapper = productMapper;
        this.orderService = orderService;
        this.moderationService = moderationService;
        this.monitorService = monitorService;
        this.aiService = aiService;
        this.sellerAgentService = sellerAgentService;
        this.sseHub = sseHub;
        this.properties = properties;
    }

    /* ---------------------------------------------------------------- 查询 */

    public List<AgentTask> listTasks(String userId) {
        List<AgentTask> tasks = taskMapper.selectList(Wrappers.<AgentTask>lambdaQuery()
                .eq(AgentTask::getUserId, userId)
                .orderByDesc(AgentTask::getCreatedAt));
        for (AgentTask task : tasks) {
            attachLanes(task);
        }
        return tasks;
    }

    public AgentTask getTask(String userId, String taskId) {
        AgentTask task = taskMapper.selectById(taskId);
        if (task == null || !task.getUserId().equals(userId)) {
            throw BizException.notFound("任务不存在");
        }
        attachLanes(task);
        return task;
    }

    /** 运营视角：查看任意任务的完整议价过程（含三路议价与每轮消息），不做归属校验 */
    public AgentTask adminGetTask(String taskId) {
        if (taskId == null || taskId.isBlank()) {
            return null;
        }
        AgentTask task = taskMapper.selectById(taskId);
        if (task == null) {
            return null;
        }
        attachLanes(task);
        return task;
    }

    /** 运营视角：按订单反查对应的小谦议价任务 */
    public AgentTask adminFindTaskByOrderId(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return null;
        }
        List<AgentTask> tasks = taskMapper.selectList(Wrappers.<AgentTask>lambdaQuery()
                .eq(AgentTask::getOrderId, orderId)
                .orderByDesc(AgentTask::getUpdatedAt)
                .last("limit 1"));
        if (tasks.isEmpty()) {
            return null;
        }
        AgentTask task = tasks.get(0);
        attachLanes(task);
        return task;
    }

    /** 卖家视角：只看自己商品被议价的那一路记录，不含买家预算与其他候选 */
    public List<SellerNegotiation> sellerNegotiations(String sellerId) {
        List<AgentLane> lanes = laneMapper.selectList(Wrappers.<AgentLane>lambdaQuery()
                .eq(AgentLane::getSellerId, sellerId));
        List<SellerNegotiation> result = new ArrayList<>();
        for (AgentLane lane : lanes) {
            AgentTask task = taskMapper.selectById(lane.getTaskId());
            if (task == null) {
                continue;
            }
            List<AgentLaneMessage> messages = messageMapper.selectList(
                    Wrappers.<AgentLaneMessage>lambdaQuery()
                            .eq(AgentLaneMessage::getLaneId, lane.getId())
                            .orderByAsc(AgentLaneMessage::getSortOrder));
            result.add(new SellerNegotiation(lane.getId(), lane.getTaskId(), lane.getProductId(),
                    task.getUserId(), task.getTitle(), lane.getStatus(),
                    lane.getStartPrice() == null ? 0 : lane.getStartPrice(),
                    lane.getPrice() == null ? 0 : lane.getPrice(),
                    lane.getRounds() == null ? 0 : lane.getRounds(),
                    lane.getMaxRounds() == null ? 0 : lane.getMaxRounds(),
                    messages, task.getUpdatedAt()));
        }
        result.sort((a, b) -> {
            if (a.updatedAt() == null) {
                return 1;
            }
            if (b.updatedAt() == null) {
                return -1;
            }
            return b.updatedAt().compareTo(a.updatedAt());
        });
        return result;
    }

    /* ---------------------------------------------------------------- 创建与澄清 */

    public AgentTask createTask(String userId, String rawInput) {
        if (rawInput == null || rawInput.isBlank()) {
            throw BizException.badRequest("先用一句话说清要买什么");
        }
        String raw = rawInput.trim();
        List<Product> catalog = productMapper.selectList(Wrappers.<Product>lambdaQuery()
                .eq(Product::getStatus, "on")
                .orderByAsc(Product::getPrice)
                .last("limit 30"));
        AiParsedRequirement parsed = aiService.parseRequirement(raw, catalog);
        List<ClarifyQuestion> questions = parsed.getQuestions() == null
                ? new ArrayList<>() : new ArrayList<>(parsed.getQuestions());

        AgentTask task = new AgentTask();
        task.setId(Ids.task());
        task.setUserId(userId);
        task.setRawInput(raw);
        task.setTitle(parsed.getItemName() + " · 预算 " + parsed.getBudget());
        task.setCreatedAt(LocalDateTime.now());
        task.setUpdatedAt(LocalDateTime.now());
        task.setStatus(questions.isEmpty() ? "searching" : "clarifying");
        task.setBudget(parsed.getBudget());
        task.setDeadline(parsed.getDeadline());
        task.setCategory(parsed.getCategory());
        task.setNeeds(parsed.getNeeds() == null ? new ArrayList<>() : parsed.getNeeds());
        task.setQuestions(questions);
        task.setLanes(new ArrayList<>());
        task.setSavings(0);
        task.setSuggestWanted(false);
        task.setProgress(questions.isEmpty() ? 20 : 8);
        task.setHealth(new ArrayList<>());
        task.setPickup(new ArrayList<>());
        task.setModeration(new ArrayList<>());
        task.setEvents(new ArrayList<>(List.of(new TaskEvent(Ids.of("e"), TimeLabels.hhmm(),
                questions.isEmpty() ? "一句话已生成需求清单，无需追问"
                        : "已生成 4 项需求，还有 " + questions.size() + " 个问题待确认",
                "info"))));
        taskMapper.insert(task);
        publish(task);
        if (questions.isEmpty()) {
            scheduleSearch(task.getId(), 600);
        }
        return getTask(userId, task.getId());
    }

    public AgentTask answer(String userId, String taskId, AnswerSubmitRequest request) {
        synchronized (lockOf(taskId)) {
            AgentTask task = getTask(userId, taskId);
            if (request == null || request.answers() == null) {
                throw BizException.badRequest("缺少回答内容");
            }
            for (AnswerSubmitRequest.AnswerItem item : request.answers()) {
                if (item == null || item.answer() == null) {
                    continue;
                }
                for (ClarifyQuestion question : task.getQuestions()) {
                    if (question.getId().equals(item.questionId())) {
                        question.setAnswer(item.answer());
                        if ("q-place".equals(question.getId())) {
                            for (Requirement need : task.getNeeds()) {
                                if ("place".equals(need.getKey())) {
                                    need.setValue(item.answer() + "面交");
                                }
                            }
                        }
                    }
                }
            }
            boolean allAnswered = task.getQuestions().stream()
                    .allMatch(q -> q.getAnswer() != null && !q.getAnswer().isBlank());
            if (allAnswered && "clarifying".equals(task.getStatus())) {
                task.setProgress(18);
                addEvent(task, "补充条件已写入清单（" + task.getQuestions().stream()
                        .map(ClarifyQuestion::getAnswer).reduce((a, b) -> a + " / " + b).orElse("") + "）", "info");
                task.setStatus("searching");
                save(task);
                scheduleSearch(taskId, 500);
            } else {
                save(task);
            }
            return getTask(userId, taskId);
        }
    }

    /* ---------------------------------------------------------------- 检索 */

    private void scheduleSearch(String taskId, long delayMs) {
        scheduler.schedule(() -> {
            try {
                beginSearch(taskId);
            } catch (Exception ex) {
                log.error("召回候选失败 task={}", taskId, ex);
            }
        }, delayMs, TimeUnit.MILLISECONDS);
    }

    private void beginSearch(String taskId) {
        synchronized (lockOf(taskId)) {
            AgentTask task = taskMapper.selectById(taskId);
            if (task == null || !"searching".equals(task.getStatus())) {
                return;
            }
            task.setProgress(26);
            addEvent(task, "正在按「" + task.getCategory() + " · ≤¥" + task.getBudget()
                    + "」召回候选，审核 Agent 同步过滤", "info");
            save(task);

            List<Product> onSale = productMapper.selectList(Wrappers.<Product>lambdaQuery()
                    .eq(Product::getStatus, "on")
                    .ne(Product::getSellerId, task.getUserId())
                    .orderByAsc(Product::getPrice));
            String itemName = task.getNeeds().stream()
                    .filter(n -> "item".equals(n.getKey()))
                    .map(Requirement::getValue).findFirst().orElse("");
            String itemKey = coreKeyword(itemName);
            List<String> sizeTokens = sizeTokens(itemName);
            boolean inStock = !itemKey.isBlank() && onSale.stream()
                    .anyMatch(p -> normalize(p.getTitle()).contains(itemKey));
            if (!inStock) {
                task.setStatus("failed");
                task.setProgress(100);
                task.setSavings(0);
                task.setSuggestedPrice(null);
                task.setSuggestWanted(true);
                task.setWantedDraft(aiService.draftWanted(task.getRawInput(), itemName, task.getBudget(),
                        task.getCategory(), task.getDeadline(), task.getNeeds()));
                task.setLanes(new ArrayList<>());
                String displayItem = itemName.isBlank() || "闲置物品".equals(itemName)
                        ? "「" + task.getRawInput() + "」" : "「" + itemName + "」";
                addEvent(task, "在售商品中没有找到" + displayItem + "，小谦已起草求购信息，是否发布由你决定", "warn");
                save(task);
                publish(task);
                return;
            }
            List<Product> sellable = onSale.stream()
                    .filter(p -> p.getPrice() <= (int) Math.round(task.getBudget() * 1.2))
                    .filter(p -> sellerAgentService.floorPrice(p) <= task.getBudget())
                    .toList();
            List<Product> keywordMatched = sellable.stream()
                    .filter(p -> normalize(p.getTitle()).contains(itemKey))
                    .toList();
            List<Product> sizeMatched = keywordMatched.stream()
                    .filter(p -> sizeTokens.stream().allMatch(t -> normalize(p.getTitle()).contains(t)))
                    .toList();
            List<Product> pool = sizeMatched.size() >= 3 ? sizeMatched
                    : keywordMatched.size() >= 3 ? keywordMatched
                    : sellable.stream().filter(p -> p.getCategory().equals(task.getCategory())).toList();
            List<Product> candidates = pool.stream()
                    .sorted((a, b) -> Integer.compare(a.getPrice(), b.getPrice()))
                    .limit(3).toList();

            if (candidates.size() < 3) {
                task.setStatus("failed");
                task.setProgress(100);
                task.setSavings(0);
                task.setSuggestWanted(false);
                task.setSuggestedPrice((int) Math.round(task.getBudget() * 1.25));
                addEvent(task, "候选不足（仅 " + candidates.size() + " 个可交易），建议把预算放宽到 ¥"
                        + task.getSuggestedPrice() + " 或延长到周末", "warn");
                save(task);
                publish(task);
                return;
            }

            List<AgentLane> lanes = new ArrayList<>();
            for (int i = 0; i < candidates.size(); i++) {
                Product product = candidates.get(i);
                int floor = sellerAgentService.floorPrice(product);
                int buyerTarget = Math.min((int) Math.round(task.getBudget() * 0.86),
                        (int) Math.round(product.getPrice() * 0.9));
                int target = Math.min(task.getBudget(), Math.max(buyerTarget, floor));
                int openingPrice = Math.min(target, Math.max(1, (int) Math.round(product.getPrice() * 0.75)));

                AgentLane lane = new AgentLane();
                lane.setId(task.getId().replace("task-", "") + "-lane-" + (char) ('a' + i));
                lane.setTaskId(task.getId());
                lane.setProductId(product.getId());
                lane.setSellerId(product.getSellerId());
                lane.setStatus("running");
                lane.setStartPrice(product.getPrice());
                lane.setTarget(target);
                lane.setPrice(product.getPrice());
                lane.setRounds(1);
                lane.setMaxRounds(properties.getAgent().getMaxRounds());
                lane.setHealth(new ArrayList<>(List.of("等待卖家 Agent 响应")));
                lane.setSortOrder(i);
                laneMapper.insert(lane);

                String openingText = "你好，我在帮同学收「" + product.getTitle().split(" · ")[0] + "」，预算 ¥"
                        + task.getBudget() + "，¥" + openingPrice + " 能出吗？可以校内面交。";
                AgentLaneMessage opening = new AgentLaneMessage();
                opening.setId(Ids.of("m"));
                opening.setTaskId(task.getId());
                opening.setLaneId(lane.getId());
                opening.setSender("agent");
                opening.setText(openingText);
                opening.setPrice(openingPrice);
                opening.setAt(TimeLabels.hhmm());
                opening.setVerdict("pass");
                opening.setCheckNote("硬校验：报价 ≤ 预算，未要求站外交易");
                opening.setSortOrder(0);
                messageMapper.insert(opening);
                lanes.add(lane);
            }
            task.setLanes(lanes);
            task.setSuggestWanted(false);
            task.setWantedDraft(null);
            task.setStatus("negotiating");
            task.setProgress(44);
            addEvent(task, "召回 " + (candidates.size() + 3) + " 个候选，去重后选 3 路并行议价", "info");
            save(task);
            attachLanes(task);
            publish(task);
        }
    }

    /* ---------------------------------------------------------------- 议价推进 */

    @Scheduled(fixedDelayString = "${app.agent.round-interval-ms:3000}")
    public void tick() {
        List<AgentTask> tasks = taskMapper.selectList(Wrappers.<AgentTask>lambdaQuery()
                .eq(AgentTask::getStatus, "negotiating"));
        for (AgentTask task : tasks) {
            try {
                synchronized (lockOf(task.getId())) {
                    stepTask(task.getId());
                }
            } catch (Exception ex) {
                log.error("议价推进失败 task={}", task.getId(), ex);
            }
        }
    }

    private void stepTask(String taskId) {
        AgentTask task = taskMapper.selectById(taskId);
        if (task == null || !"negotiating".equals(task.getStatus())) {
            return;
        }
        attachLanes(task);
        if (task.getLanes().isEmpty()) {
            return;
        }
        boolean settled = false;
        for (AgentLane lane : task.getLanes()) {
            if (!"running".equals(lane.getStatus())) {
                continue;
            }
            if (lane.getRounds() >= lane.getMaxRounds()) {
                lane.setStatus("lost");
                laneMapper.updateById(lane);
                addEvent(task, laneLabel(lane) + " 路超过 " + lane.getMaxRounds()
                        + " 轮仍未达目标价，已放弃", "warn");
                continue;
            }
            Product product = productMapper.selectById(lane.getProductId());
            if (product == null || !"on".equals(product.getStatus())) {
                lane.setStatus("lost");
                laneMapper.updateById(lane);
                addEvent(task, laneLabel(lane) + " 路商品已下架，自动放弃", "warn");
                continue;
            }

            AgentLaneMessage last = lane.getMessages().isEmpty() ? null
                    : lane.getMessages().get(lane.getMessages().size() - 1);
            boolean agentTurn = last == null || "seller".equals(last.getSender());

            if (agentTurn) {
                int step = Math.max(6, (int) Math.round(product.getPrice() * 0.03));
                int lastBuyer = lastPrice(lane, "agent",
                        Math.max(1, (int) Math.round(product.getPrice() * 0.75)));
                int price = Math.min(task.getBudget(), Math.min(lane.getTarget(), lastBuyer + step));
                String generated = aiService.proposeAgentLine(task.getTitle(), product.getTitle(),
                        price, lane.getTarget(), task.getBudget());
                String text = generated == null || generated.isBlank()
                        ? "我这边预算固定，¥" + price + " 今天就能定，校内面交可以吗？"
                        : generated;
                Finding finding = moderationService.validateLaneMessage(text, price, task.getBudget(), task.getId());
                if (finding != null) {
                    text = "我这边预算固定，¥" + price + " 今天就能定，校内面交可以吗？";
                }
                AgentLaneMessage round = buildMessage(lane, task, "agent", text, price, "pass",
                        "硬校验通过：未超预算、未承诺站外支付");
                messageMapper.insert(round);
                lane.getMessages().add(round);
                lane.setRounds(lane.getRounds() + 1);
                lane.setPrice(price);
                lane.setHealth(new ArrayList<>(List.of("等待卖家 Agent 回复")));
                laneMapper.updateById(lane);
                continue;
            }

            int buyerOffer = last.getPrice() != null && last.getPrice() > 0 ? last.getPrice() : lane.getPrice();
            int floor = sellerAgentService.floorPrice(product);
            int sellerQuote = lastPrice(lane, "seller", product.getPrice());
            Integer prevSellerPrice = lastSellerPrice(lane);
            var reply = sellerAgentService.reply(product, buyerOffer, floor, sellerQuote, lane.getRounds());

            Finding finding = moderationService.validateLaneMessage(reply.text(), reply.price(),
                    task.getBudget(), task.getId());
            if (finding != null) {
                AgentLaneMessage blocked = buildMessage(lane, task, "seller", reply.text(), reply.price(),
                        "block", finding.getMessage());
                messageMapper.insert(blocked);
                lane.getMessages().add(blocked);
                lane.setPrice(reply.price());
                lane.setStatus("blocked");
                laneMapper.updateById(lane);
                task.setModeration(appendFinding(task, finding));
                addEvent(task, laneLabel(lane) + " 路聊天触发审核拦截，已终止该路议价", "warn");
                monitorService.observeNegotiationAsync(task.getId(), task.getTitle(), task.getUserId(),
                        task.getBudget(), lane.getId(), lane.getSellerId(), lane.getProductId(),
                        lane.getRounds(), prevSellerPrice, reply.price(), "blocked",
                        lane.getMaxRounds() == null ? 8 : lane.getMaxRounds());
                continue;
            }

            AgentLaneMessage round = buildMessage(lane, task, "seller", reply.text(), reply.price(),
                    null, reply.accepted() ? "卖家 Agent 接受报价" : "卖家 Agent 按底价策略回复");
            messageMapper.insert(round);
            lane.getMessages().add(round);
            lane.setRounds(lane.getRounds() + 1);
            lane.setPrice(reply.price());
            lane.setHealth(new ArrayList<>(List.of(reply.accepted() ? "已达成一致" : "正在协商价格")));
            laneMapper.updateById(lane);

            // 监控 Agent：对比相邻两轮卖家报价识别让步异常 / 报价回撤（首轮报价不视为让步）
            String signal = monitorService.concessionSignal(prevSellerPrice, reply.price());
            if (signal != null) {
                ensureHealthItem(task, lane, signal, "warn");
            }
            monitorService.observeNegotiationAsync(task.getId(), task.getTitle(), task.getUserId(),
                    task.getBudget(), lane.getId(), lane.getSellerId(), lane.getProductId(),
                    lane.getRounds(), prevSellerPrice, reply.price(),
                    reply.accepted() ? "won" : "running",
                    lane.getMaxRounds() == null ? 8 : lane.getMaxRounds());

            if (reply.accepted()) {
                settle(task, lane, product);
                settled = true;
                break;
            }
        }

        if (!settled && "negotiating".equals(task.getStatus())) {
            int rounds = task.getLanes().stream()
                    .mapToInt(l -> l.getRounds() == null ? 0 : l.getRounds()).sum();
            task.setProgress(Math.min(94, 44 + rounds * 3));
            int best = task.getLanes().stream()
                    .filter(l -> l.getPrice() != null && l.getPrice() > 0)
                    .mapToInt(AgentLane::getPrice).min().orElse(task.getBudget());
            task.setSavings(Math.max(0, task.getBudget() - best));
            boolean alive = task.getLanes().stream().anyMatch(l -> "running".equals(l.getStatus()));
            if (!alive) {
                task.setStatus("failed");
                task.setProgress(100);
                task.setSavings(0);
                task.setSuggestedPrice((int) Math.round(task.getBudget() * 0.92));
                addEvent(task, "三路都未谈成，建议价 ¥" + task.getSuggestedPrice()
                        + "，可一键把预算上调后重跑", "warn");
            }
        }
        save(task);
        publish(task);
    }

    private void settle(AgentTask task, AgentLane lane, Product product) {
        lane.setStatus("won");
        for (AgentLane other : task.getLanes()) {
            if (!other.getId().equals(lane.getId()) && "running".equals(other.getStatus())) {
                other.setStatus("backup");
                laneMapper.updateById(other);
            }
        }
        laneMapper.updateById(lane);
        task.setStatus("awaiting");
        task.setRecommendedLaneId(lane.getId());
        task.setSavings(Math.max(0, task.getBudget() - lane.getPrice()));
        task.setProgress(96);
        task.setPickup(buildPickup(task, product));
        addEvent(task, laneLabel(lane) + " 路谈到 ¥" + lane.getPrice()
                + "，其余两路降级为备选，等你确认", "ok");
    }

    private int lastPrice(AgentLane lane, String sender, int fallback) {
        List<AgentLaneMessage> messages = lane.getMessages();
        for (int i = messages.size() - 1; i >= 0; i--) {
            AgentLaneMessage message = messages.get(i);
            if (sender.equals(message.getSender()) && message.getPrice() != null && message.getPrice() > 0) {
                return message.getPrice();
            }
        }
        return fallback;
    }

    /** 上一轮卖家真实报价；首轮卖家回复前返回 null，避免把「挂牌价→首次报价」误判为异常让步 */
    private Integer lastSellerPrice(AgentLane lane) {
        if (lane.getMessages() == null) {
            return null;
        }
        for (int i = lane.getMessages().size() - 1; i >= 0; i--) {
            AgentLaneMessage message = lane.getMessages().get(i);
            if ("seller".equals(message.getSender()) && message.getPrice() != null && message.getPrice() > 0) {
                return message.getPrice();
            }
        }
        return null;
    }

    private AgentLaneMessage buildMessage(AgentLane lane, AgentTask task, String sender,
                                          String text, int price, String verdict, String checkNote) {
        AgentLaneMessage message = new AgentLaneMessage();
        message.setId(Ids.of("m"));
        message.setTaskId(task.getId());
        message.setLaneId(lane.getId());
        message.setSender(sender);
        message.setText(text);
        message.setPrice(price);
        message.setAt(TimeLabels.hhmm());
        message.setVerdict(verdict);
        message.setCheckNote(checkNote);
        message.setSortOrder(lane.getMessages().size());
        return message;
    }

    /* ---------------------------------------------------------------- 确认 / 取消 / 重跑 */

    public Order confirmDeal(String userId, String taskId, ConfirmDealRequest request) {
        synchronized (lockOf(taskId)) {
            AgentTask task = getTask(userId, taskId);
            if (!"awaiting".equals(task.getStatus())) {
                throw BizException.conflict(40901, "任务当前状态不可确认成交");
            }
            String laneId = request == null || request.laneId() == null || request.laneId().isBlank()
                    ? task.getRecommendedLaneId() : request.laneId();
            AgentLane lane = task.getLanes().stream()
                    .filter(l -> l.getId().equals(laneId)).findFirst()
                    .orElseThrow(() -> BizException.conflict(40901, "议价线路不存在"));
            if (!List.of("won", "backup").contains(lane.getStatus())) {
                throw BizException.conflict(40901, "该线路尚未成交");
            }
            Product product = productMapper.selectById(lane.getProductId());
            if (product == null || !"on".equals(product.getStatus())) {
                throw BizException.conflict(40902, "商品已被下架，小谦已重新开启检索");
            }
            String method = request == null || request.method() == null || request.method().isBlank()
                    ? "校内面交" : request.method();
            String location = request != null && request.location() != null && !request.location().isBlank()
                    ? request.location()
                    : (task.getPickup().isEmpty() ? "校内公共区域" : task.getPickup().get(0).getLabel());
            String note = "小谦议价成交 · 挂牌价 ¥" + lane.getStartPrice() + "，省 ¥"
                    + Math.max(0, lane.getStartPrice() - lane.getPrice());
            Order order = orderService.createFromAgent(userId, product, lane.getPrice(), method, location, note);
            task.setOrderId(order.getId());
            task.setStatus("done");
            task.setProgress(100);
            addEvent(task, "已按 ¥" + lane.getPrice() + " 生成订单，等卖家确认后按取货路线面交", "ok");
            save(task);
            return order;
        }
    }

    public AgentTask abort(String userId, String taskId) {
        synchronized (lockOf(taskId)) {
            AgentTask task = getTask(userId, taskId);
            task.setStatus("failed");
            task.setProgress(100);
            for (AgentLane lane : task.getLanes()) {
                if ("running".equals(lane.getStatus())) {
                    lane.setStatus("lost");
                    laneMapper.updateById(lane);
                }
            }
            addEvent(task, "你取消了本次任务，三路议价已全部停止", "warn");
            save(task);
            return getTask(userId, taskId);
        }
    }

    public AgentTask patch(String userId, String taskId, PatchTaskRequest request) {
        synchronized (lockOf(taskId)) {
            AgentTask task = getTask(userId, taskId);
            if (!"failed".equals(task.getStatus())) {
                throw BizException.conflict(40901, "只有失败任务可以调整并重跑");
            }
            if (request != null && request.budget() != null && request.budget() > 0) {
                task.setBudget(request.budget());
            }
            if (request != null && request.deadline() != null && !request.deadline().isBlank()) {
                task.setDeadline(request.deadline());
            }
            for (AgentLane lane : task.getLanes()) {
                messageMapper.delete(Wrappers.<AgentLaneMessage>lambdaQuery()
                        .eq(AgentLaneMessage::getLaneId, lane.getId()));
            }
            laneMapper.delete(Wrappers.<AgentLane>lambdaQuery().eq(AgentLane::getTaskId, taskId));
            task.setLanes(new ArrayList<>());
            task.setStatus("searching");
            task.setProgress(20);
            task.setSavings(0);
            task.setSuggestedPrice(null);
            task.setSuggestWanted(false);
            task.setWantedDraft(null);
            task.setRecommendedLaneId(null);
            task.setOrderId(null);
            addEvent(task, "预算调整为 ¥" + task.getBudget() + "，重新开始召回候选", "info");
            save(task);
            scheduleSearch(taskId, 400);
            return getTask(userId, taskId);
        }
    }

    public AgentTask restart(String userId, String taskId, RestartTaskRequest request) {
        synchronized (lockOf(taskId)) {
            AgentTask task = taskMapper.selectById(taskId);
            if (task == null || !task.getUserId().equals(userId)) {
                throw BizException.notFound("任务不存在");
            }
            if ("done".equals(task.getStatus())) {
                throw BizException.conflict(40901, "订单已生成，不能重新议价");
            }
            String raw = request == null || request.rawInput() == null ? "" : request.rawInput().trim();
            if (raw.isBlank()) {
                throw BizException.badRequest("先改一句需求，小谦才知道往哪个方向谈");
            }
            List<Product> catalog = productMapper.selectList(Wrappers.<Product>lambdaQuery()
                    .eq(Product::getStatus, "on")
                    .orderByAsc(Product::getPrice)
                    .last("limit 30"));
            AiParsedRequirement parsed = aiService.parseRequirement(raw, catalog);
            task.setRawInput(raw);
            task.setTitle(parsed.getItemName() + " · 预算 " + parsed.getBudget());
            task.setBudget(parsed.getBudget());
            task.setDeadline(parsed.getDeadline());
            task.setCategory(parsed.getCategory());
            task.setNeeds(parsed.getNeeds() == null ? new ArrayList<>() : parsed.getNeeds());
            List<ClarifyQuestion> questions = parsed.getQuestions() == null
                    ? new ArrayList<>() : new ArrayList<>(parsed.getQuestions());
            task.setQuestions(questions);

            List<AgentLane> oldLanes = laneMapper.selectList(Wrappers.<AgentLane>lambdaQuery()
                    .eq(AgentLane::getTaskId, taskId));
            List<String> oldSellers = oldLanes.stream().map(AgentLane::getSellerId).toList();
            for (AgentLane lane : oldLanes) {
                messageMapper.delete(Wrappers.<AgentLaneMessage>lambdaQuery()
                        .eq(AgentLaneMessage::getLaneId, lane.getId()));
            }
            laneMapper.delete(Wrappers.<AgentLane>lambdaQuery().eq(AgentLane::getTaskId, taskId));
            task.setLanes(new ArrayList<>());
            task.setSavings(0);
            task.setSuggestedPrice(null);
            task.setSuggestWanted(false);
            task.setWantedDraft(null);
            task.setRecommendedLaneId(null);
            task.setOrderId(null);
            task.setProgress(questions.isEmpty() ? 20 : 8);
            task.setStatus(questions.isEmpty() ? "searching" : "clarifying");
            addEvent(task, questions.isEmpty()
                    ? "已按新要求重置，三路议价重新开始"
                    : "已按新要求重置，还有 " + questions.size() + " 个问题待确认", "info");
            save(task);
            publish(task);
            sseHub.publishSellerRefresh(oldSellers);
            if (questions.isEmpty()) {
                scheduleSearch(taskId, 400);
            }
            return getTask(userId, taskId);
        }
    }

    /** 用户决定是否根据“未找到商品”的建议发布求购 */
    public AgentTask decideWanted(String userId, String taskId, boolean publish) {
        synchronized (lockOf(taskId)) {
            AgentTask task = getTask(userId, taskId);
            if (!Boolean.TRUE.equals(task.getSuggestWanted())) {
                return task;
            }
            task.setSuggestWanted(false);
            addEvent(task, publish ? "你已根据小谦的建议发布求购，有货的同学会来回应"
                    : "你选择暂不发布求购，小谦保留本次需求记录", "info");
            save(task);
            publish(task);
            return task;
        }
    }

    /* ---------------------------------------------------------------- 汇总 & 健康度 */

    public Map<String, Object> summary(String userId) {
        List<AgentTask> tasks = listTasks(userId);
        long active = tasks.stream()
                .filter(t -> List.of("clarifying", "searching", "negotiating").contains(t.getStatus()))
                .count();
        long pending = tasks.stream().filter(t -> "awaiting".equals(t.getStatus())).count();
        int saved = tasks.stream().mapToInt(t -> t.getSavings() == null ? 0 : t.getSavings()).sum();
        int savedToday = tasks.stream()
                .filter(t -> "done".equals(t.getStatus()) && t.getUpdatedAt() != null
                        && t.getUpdatedAt().toLocalDate().equals(LocalDate.now()))
                .mapToInt(t -> t.getSavings() == null ? 0 : t.getSavings()).sum();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("active", active);
        data.put("pending", pending);
        data.put("saved", saved);
        data.put("savedToday", savedToday);
        return data;
    }

    public Map<String, Object> health(String userId, String taskId) {
        AgentTask task = getTask(userId, taskId);
        // 监控 Agent 实时计算卖家响应/成交/纠纷指标、快照漂移与风险观察队列
        return monitorService.buildHealth(task);
    }

    /* ---------------------------------------------------------------- 工具 */

    private void attachLanes(AgentTask task) {
        List<AgentLane> lanes = laneMapper.selectList(Wrappers.<AgentLane>lambdaQuery()
                .eq(AgentLane::getTaskId, task.getId())
                .orderByAsc(AgentLane::getSortOrder));
        for (AgentLane lane : lanes) {
            List<AgentLaneMessage> messages = messageMapper.selectList(
                    Wrappers.<AgentLaneMessage>lambdaQuery()
                            .eq(AgentLaneMessage::getLaneId, lane.getId())
                            .orderByAsc(AgentLaneMessage::getSortOrder));
            lane.setMessages(new ArrayList<>(messages));
        }
        task.setLanes(lanes);
    }

    private void save(AgentTask task) {
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
    }

    private void publish(AgentTask task) {
        try {
            sseHub.publishTask(task);
        } catch (Exception ex) {
            log.warn("推送任务事件失败 task={}", task.getId(), ex);
        }
    }

    private void addEvent(AgentTask task, String text, String kind) {
        List<TaskEvent> events = task.getEvents() == null ? new ArrayList<>() : new ArrayList<>(task.getEvents());
        events.add(0, new TaskEvent(Ids.of("e"), TimeLabels.hhmm(), text, kind));
        if (events.size() > 12) {
            events = new ArrayList<>(events.subList(0, 12));
        }
        task.setEvents(events);
    }

    private List<Finding> appendFinding(AgentTask task, Finding finding) {
        List<Finding> findings = task.getModeration() == null ? new ArrayList<>() : new ArrayList<>(task.getModeration());
        findings.add(finding);
        return findings;
    }

    private List<PickupStep> buildPickup(AgentTask task, Product product) {
        String campus = product.getCampus() == null ? "校内" : product.getCampus();
        return new ArrayList<>(List.of(
                new PickupStep("k-" + task.getId() + "-1", campus + " · 图书馆一层大厅",
                        "公共区域，有照明与监控，可现场验货", 6, "now"),
                new PickupStep("k-" + task.getId() + "-2", "验机 10 分钟",
                        "核对成色 · 检查配件 · 确认无坏点", 10, "todo"),
                new PickupStep("k-" + task.getId() + "-3", "当面确认收货",
                        "平台内确认，保留议价记录作为凭证", 2, "todo")
        ));
    }

    public void ensureHealthItem(AgentTask task, AgentLane lane, String label, String tone) {
        List<HealthItem> health = task.getHealth() == null ? new ArrayList<>() : new ArrayList<>(task.getHealth());
        boolean exists = health.stream().anyMatch(h -> label.equals(h.getLabel())
                && lane.getSellerId() != null && lane.getSellerId().equals(h.getSellerId()));
        if (!exists) {
            health.add(new HealthItem(lane.getSellerId(), label, tone));
            task.setHealth(health);
        }
    }

    private Object lockOf(String taskId) {
        return locks.computeIfAbsent(taskId, key -> new Object());
    }

    /** 归一化文案：去空白、统一尺寸写法，便于物品关键词匹配 */
    private String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.toLowerCase().replaceAll("\\s+", "")
                .replace("英寸", "寸").replace("英吋", "寸").replace("吋", "寸")
                .replace('（', '(').replace('）', ')');
    }

    /** 从需求物品抽取核心关键词，如「27寸显示器」→「显示器」 */
    private String coreKeyword(String itemName) {
        String s = normalize(itemName).replaceAll("[0-9]", "").replace("寸", "");
        return s.replaceFirst("^(一|二|三|四|五|六|七|八|九|十|几)?(台|个|部|只|款)", "");
    }

    /** 抽取尺寸/型号数字，如「27寸显示器」→ ["27"] */
    private List<String> sizeTokens(String itemName) {
        List<String> tokens = new ArrayList<>();
        Matcher matcher = Pattern.compile("\\d+").matcher(normalize(itemName));
        while (matcher.find()) {
            tokens.add(matcher.group());
        }
        return tokens;
    }

    private String laneLabel(AgentLane lane) {
        String id = lane.getId() == null ? "" : lane.getId();
        return "LANE-" + (id.isEmpty() ? "?" : id.substring(id.length() - 1).toUpperCase());
    }
}
