package com.linnea.tradingagent.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.dto.LlmAction;
import com.linnea.tradingagent.dto.ProfileAgentOutput;
import com.linnea.tradingagent.dto.ProfileBudget;
import com.linnea.tradingagent.dto.ProfileCandidate;
import com.linnea.tradingagent.dto.ProfileHypothesis;
import com.linnea.tradingagent.dto.ProfileInterest;
import com.linnea.tradingagent.dto.ProfileReasoningStep;
import com.linnea.tradingagent.entity.Favorite;
import com.linnea.tradingagent.entity.Order;
import com.linnea.tradingagent.entity.Post;
import com.linnea.tradingagent.entity.PostComment;
import com.linnea.tradingagent.entity.PostLike;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.entity.User;
import com.linnea.tradingagent.entity.UserEvent;
import com.linnea.tradingagent.entity.UserProfile;
import com.linnea.tradingagent.entity.UserRecommendation;
import com.linnea.tradingagent.entity.Wanted;
import com.linnea.tradingagent.mapper.FavoriteMapper;
import com.linnea.tradingagent.mapper.OrderMapper;
import com.linnea.tradingagent.mapper.PostCommentMapper;
import com.linnea.tradingagent.mapper.PostLikeMapper;
import com.linnea.tradingagent.mapper.PostMapper;
import com.linnea.tradingagent.mapper.ProductMapper;
import com.linnea.tradingagent.mapper.UserEventMapper;
import com.linnea.tradingagent.mapper.UserMapper;
import com.linnea.tradingagent.mapper.UserProfileMapper;
import com.linnea.tradingagent.mapper.UserRecommendationMapper;
import com.linnea.tradingagent.mapper.WantedMapper;

/**
 * 画像与推荐 Agent「小知」。
 *
 * 不是「统计打标签 → 按标签过滤」的传统画像：Agent 通过自主多轮推理循环
 * （观察行为证据 → 提出显性/关联/场景需求假设 → 调工具检索库存/详情/比价验证 →
 * 候选不足或价格偏离时修正假设 → 决策并沉淀记忆）推断用户可能真正需要的商品。
 * 配置大模型时由模型驱动动作循环；未配置或调用失败时由规则推理器走同一套
 * 工具与假设修正流程，保证演示链路始终可用。推理轨迹只落库供运营后台排查，不向用户展示。
 */
@Service
public class ProfileAgentService {

    private static final Logger log = LoggerFactory.getLogger(ProfileAgentService.class);

    private static final int MAX_RECS = 12;
    private static final int MAX_LLM_STEPS = 7;
    private static final int EVENT_WINDOW_DAYS = 60;
    private static final int AUTO_COOLDOWN_SECONDS = 30;
    private static final DateTimeFormatter SHORT_TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private static final Set<String> IMPORTANT_EVENTS = Set.of(
            UserEventService.FAVORITE, UserEventService.UNFAVORITE, UserEventService.COMMENT,
            UserEventService.POST, UserEventService.WANTED, UserEventService.ORDER,
            UserEventService.REC_DISMISS, UserEventService.SEARCH);

    /** 物品词表：用于从标题/正文/搜索词中抽取需求主题并映射品类（长词在前，先匹配先得） */
    private static final Map<String, String> TERM_CATEGORY = new LinkedHashMap<>();

    /** 场景关键词：判断用户处在什么生活/学习场景里 */
    private static final Map<String, List<String>> SCENARIO_HINTS = new LinkedHashMap<>();

    /** 场景 → 可能关联的需求词（Agent 做关联/场景推理的先验知识） */
    private static final Map<String, List<String>> SCENARIO_TERMS = new LinkedHashMap<>();

    private static final Map<String, String> CATEGORY_SCENARIO = Map.of(
            "数码", "桌面数码", "书籍", "考研备考", "生活", "宿舍生活", "运动", "运动出行",
            "乐器", "音乐练习", "美妆", "美妆护肤", "户外", "户外露营", "服饰", "服饰穿搭");

    static {
        TERM_CATEGORY.put("机械键盘", "数码");
        TERM_CATEGORY.put("便携显示器", "数码");
        TERM_CATEGORY.put("蓝牙耳机", "数码");
        TERM_CATEGORY.put("平板支架", "数码");
        TERM_CATEGORY.put("数据线套装", "数码");
        TERM_CATEGORY.put("无线鼠标", "数码");
        TERM_CATEGORY.put("充电宝", "数码");
        TERM_CATEGORY.put("显示器", "数码");
        TERM_CATEGORY.put("支架", "数码");
        TERM_CATEGORY.put("键盘", "数码");
        TERM_CATEGORY.put("鼠标", "数码");
        TERM_CATEGORY.put("耳机", "数码");
        TERM_CATEGORY.put("平板", "数码");
        TERM_CATEGORY.put("iPad", "数码");
        TERM_CATEGORY.put("手机", "数码");
        TERM_CATEGORY.put("相机", "数码");

        TERM_CATEGORY.put("考研政治", "书籍");
        TERM_CATEGORY.put("考研英语", "书籍");
        TERM_CATEGORY.put("专业课笔记", "书籍");
        TERM_CATEGORY.put("计算机基础教材", "书籍");
        TERM_CATEGORY.put("考研", "书籍");
        TERM_CATEGORY.put("真题", "书籍");
        TERM_CATEGORY.put("四六级", "书籍");
        TERM_CATEGORY.put("线性代数", "书籍");
        TERM_CATEGORY.put("高等数学", "书籍");
        TERM_CATEGORY.put("教材", "书籍");
        TERM_CATEGORY.put("习题册", "书籍");
        TERM_CATEGORY.put("课外读物", "书籍");
        TERM_CATEGORY.put("笔记", "书籍");

        TERM_CATEGORY.put("护眼台灯", "生活");
        TERM_CATEGORY.put("桌面收纳", "生活");
        TERM_CATEGORY.put("置物架", "生活");
        TERM_CATEGORY.put("保温杯", "生活");
        TERM_CATEGORY.put("小风扇", "生活");
        TERM_CATEGORY.put("小冰箱", "生活");
        TERM_CATEGORY.put("加湿器", "生活");
        TERM_CATEGORY.put("床帘", "生活");
        TERM_CATEGORY.put("镜子", "生活");
        TERM_CATEGORY.put("被子", "生活");
        TERM_CATEGORY.put("收纳", "生活");
        TERM_CATEGORY.put("台灯", "生活");

        TERM_CATEGORY.put("羽毛球拍", "运动");
        TERM_CATEGORY.put("网球拍", "运动");
        TERM_CATEGORY.put("自行车", "运动");
        TERM_CATEGORY.put("山地车", "运动");
        TERM_CATEGORY.put("滑板", "运动");
        TERM_CATEGORY.put("瑜伽垫", "运动");
        TERM_CATEGORY.put("运动水壶", "运动");
        TERM_CATEGORY.put("跳绳", "运动");
        TERM_CATEGORY.put("哑铃", "运动");
        TERM_CATEGORY.put("篮球", "运动");

        TERM_CATEGORY.put("尤克里里", "乐器");
        TERM_CATEGORY.put("电子琴", "乐器");
        TERM_CATEGORY.put("吉他", "乐器");
        TERM_CATEGORY.put("口琴", "乐器");
        TERM_CATEGORY.put("谱架", "乐器");
        TERM_CATEGORY.put("节拍器", "乐器");

        TERM_CATEGORY.put("化妆刷", "美妆");
        TERM_CATEGORY.put("粉底液", "美妆");
        TERM_CATEGORY.put("护手霜", "美妆");
        TERM_CATEGORY.put("香水", "美妆");
        TERM_CATEGORY.put("化妆包", "美妆");
        TERM_CATEGORY.put("口红", "美妆");
        TERM_CATEGORY.put("眉笔", "美妆");
        TERM_CATEGORY.put("面膜", "美妆");

        TERM_CATEGORY.put("露营灯", "户外");
        TERM_CATEGORY.put("折叠椅", "户外");
        TERM_CATEGORY.put("登山杖", "户外");
        TERM_CATEGORY.put("野餐垫", "户外");
        TERM_CATEGORY.put("双肩包", "户外");
        TERM_CATEGORY.put("晴雨伞", "户外");
        TERM_CATEGORY.put("帐篷", "户外");

        TERM_CATEGORY.put("帆布鞋", "服饰");
        TERM_CATEGORY.put("牛仔裤", "服饰");
        TERM_CATEGORY.put("棒球帽", "服饰");
        TERM_CATEGORY.put("冬季外套", "服饰");
        TERM_CATEGORY.put("卫衣", "服饰");
        TERM_CATEGORY.put("外套", "服饰");
        TERM_CATEGORY.put("围巾", "服饰");
        TERM_CATEGORY.put("衬衫", "服饰");

        SCENARIO_HINTS.put("考研备考", List.of("考研", "真题", "政治", "英语一", "英语二", "线性代数",
                "高数", "高数", "教材", "四六级", "专业课", "复习", "备考", "图书馆", "上岸"));
        SCENARIO_HINTS.put("桌面数码", List.of("显示器", "键盘", "鼠标", "平板", "ipad", "电脑", "代码",
                "双屏", "桌面", "耳机", "充电宝", "数码", "写代码"));
        SCENARIO_HINTS.put("运动出行", List.of("自行车", "山地车", "修车", "骑行", "滑板", "羽毛球",
                "网球", "篮球", "哑铃", "瑜伽", "跳绳", "跑步", "运动"));
        SCENARIO_HINTS.put("音乐练习", List.of("吉他", "尤克里里", "电子琴", "口琴", "乐器", "练琴", "谱子", "社团"));
        SCENARIO_HINTS.put("户外露营", List.of("露营", "帐篷", "户外", "野餐", "登山"));
        SCENARIO_HINTS.put("宿舍生活", List.of("宿舍", "收纳", "台灯", "保温杯", "风扇", "冰箱", "被子",
                "加湿器", "置物架", "床帘", "镜子"));
        SCENARIO_HINTS.put("美妆护肤", List.of("化妆", "口红", "面膜", "护肤", "粉底", "眉笔", "香水", "护手霜"));
        SCENARIO_HINTS.put("服饰穿搭", List.of("卫衣", "牛仔裤", "帆布鞋", "外套", "穿搭", "围巾", "棒球帽", "衬衫"));

        SCENARIO_TERMS.put("考研备考", List.of("考研政治", "考研英语", "考研", "护眼台灯", "蓝牙耳机", "桌面收纳", "保温杯"));
        SCENARIO_TERMS.put("桌面数码", List.of("机械键盘", "显示器", "无线鼠标", "蓝牙耳机", "桌面收纳", "平板支架"));
        SCENARIO_TERMS.put("运动出行", List.of("自行车", "滑板", "运动水壶", "双肩包"));
        SCENARIO_TERMS.put("音乐练习", List.of("吉他", "尤克里里", "谱架", "节拍器"));
        SCENARIO_TERMS.put("户外露营", List.of("帐篷", "露营灯", "折叠椅", "野餐垫", "登山杖"));
        SCENARIO_TERMS.put("宿舍生活", List.of("护眼台灯", "桌面收纳", "保温杯", "小风扇", "床帘"));
        SCENARIO_TERMS.put("美妆护肤", List.of("化妆刷", "口红", "面膜", "眉笔", "化妆包"));
        SCENARIO_TERMS.put("服饰穿搭", List.of("卫衣", "牛仔裤", "帆布鞋", "棒球帽", "围巾"));
    }

    private final UserEventMapper eventMapper;
    private final UserProfileMapper profileMapper;
    private final UserRecommendationMapper recommendationMapper;
    private final UserMapper userMapper;
    private final ProductMapper productMapper;
    private final OrderMapper orderMapper;
    private final WantedMapper wantedMapper;
    private final PostMapper postMapper;
    private final PostCommentMapper postCommentMapper;
    private final PostLikeMapper postLikeMapper;
    private final FavoriteMapper favoriteMapper;
    private final UserEventService eventService;
    private final AiService aiService;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final Executor executor;

    private final Set<String> running = ConcurrentHashMap.newKeySet();
    private final Set<String> dirty = ConcurrentHashMap.newKeySet();
    private final Set<String> forceQueued = ConcurrentHashMap.newKeySet();

    public ProfileAgentService(UserEventMapper eventMapper, UserProfileMapper profileMapper,
                               UserRecommendationMapper recommendationMapper, UserMapper userMapper,
                               ProductMapper productMapper, OrderMapper orderMapper,
                               WantedMapper wantedMapper, PostMapper postMapper,
                               PostCommentMapper postCommentMapper, PostLikeMapper postLikeMapper,
                               FavoriteMapper favoriteMapper, UserEventService eventService,
                               AiService aiService,
                               @Qualifier("profileExecutor") Executor executor) {
        this.eventMapper = eventMapper;
        this.profileMapper = profileMapper;
        this.recommendationMapper = recommendationMapper;
        this.userMapper = userMapper;
        this.productMapper = productMapper;
        this.orderMapper = orderMapper;
        this.wantedMapper = wantedMapper;
        this.postMapper = postMapper;
        this.postCommentMapper = postCommentMapper;
        this.postLikeMapper = postLikeMapper;
        this.favoriteMapper = favoriteMapper;
        this.eventService = eventService;
        this.aiService = aiService;
        this.executor = executor;
    }

    /* ---------------------------------------------------------------- 对外能力 */

    public UserProfile getProfile(String userId) {
        return profileMapper.selectById(userId);
    }

    /**
     * 保证用户有可用画像：首次访问先用规则推理器快速产出（毫秒级），
     * 若配置了大模型，再异步让大模型完成一轮深度推理并覆盖结果。
     */
    public UserProfile ensureProfile(String userId) {
        UserProfile profile = profileMapper.selectById(userId);
        if (profile != null) {
            return profile;
        }
        profile = refresh(userId, "init", true);
        if (aiService.enabled()) {
            scheduleRefresh(userId, true);
        }
        return profile;
    }

    public void notifyActivity(String userId, String eventType) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        scheduleRefresh(userId, IMPORTANT_EVENTS.contains(eventType));
    }

    public List<UserRecommendation> latestRecommendations(String userId) {
        return recommendationMapper.selectList(Wrappers.<UserRecommendation>lambdaQuery()
                .eq(UserRecommendation::getUserId, userId)
                .orderByAsc(UserRecommendation::getRankOrder));
    }

    /** 排除项：自己的商品、已收藏、已下单（未取消）、已标记不感兴趣 */
    public Set<String> excludedProductIds(String userId) {
        Set<String> ids = new LinkedHashSet<>();
        ids.addAll(eventService.dismissedProductIds(userId));
        List<Favorite> favorites = favoriteMapper.selectList(
                Wrappers.<Favorite>lambdaQuery().eq(Favorite::getUserId, userId));
        for (Favorite favorite : favorites) {
            ids.add(favorite.getProductId());
        }
        List<Order> orders = orderMapper.selectList(
                Wrappers.<Order>lambdaQuery().eq(Order::getBuyerId, userId));
        for (Order order : orders) {
            if (!"已取消".equals(order.getStatus()) && order.getProductId() != null) {
                ids.add(order.getProductId());
            }
        }
        List<Product> own = productMapper.selectList(
                Wrappers.<Product>lambdaQuery().eq(Product::getSellerId, userId).select(Product::getId));
        for (Product product : own) {
            ids.add(product.getId());
        }
        return ids;
    }

    /* ---------------------------------------------------------------- 异步刷新（合并/去抖/冷却） */

    private void scheduleRefresh(String userId, boolean force) {
        if (force) {
            forceQueued.add(userId);
        }
        if (!running.add(userId)) {
            dirty.add(userId);
            return;
        }
        executor.execute(() -> runLoop(userId));
    }

    private void runLoop(String userId) {
        try {
            while (true) {
                dirty.remove(userId);
                boolean force = forceQueued.remove(userId);
                try {
                    UserProfile existing = profileMapper.selectById(userId);
                    boolean coolingDown = existing != null && existing.getLastReasonedAt() != null
                            && existing.getLastReasonedAt().isAfter(LocalDateTime.now().minusSeconds(AUTO_COOLDOWN_SECONDS));
                    if (force || !coolingDown) {
                        refresh(userId, force ? "event" : "auto", false);
                    }
                } catch (Exception ex) {
                    log.warn("画像 Agent 异步推理失败 userId={}：{}", userId, ex.getMessage());
                }
                if (!dirty.contains(userId)) {
                    break;
                }
            }
        } finally {
            running.remove(userId);
            if (dirty.contains(userId) && running.add(userId)) {
                executor.execute(() -> runLoop(userId));
            }
        }
    }

    /** 执行一轮完整推理并落库。forceRuleOnly=true 时跳过模型（用于首次快速响应） */
    public UserProfile refresh(String userId, String trigger, boolean forceRuleOnly) {
        ReasonResult result;
        if (!forceRuleOnly && aiService.enabled()) {
            try {
                result = runLlmReasoner(userId);
                log.info("画像 Agent 完成大模型推理 userId={} steps={} recs={}", userId,
                        result.trace().size(), result.output().getRecommendations().size());
            } catch (Exception ex) {
                log.warn("画像 Agent 大模型推理失败，降级为规则推理 userId={}：{}", userId, ex.getMessage());
                result = runRuleReasoner(userId);
            }
        } else {
            result = runRuleReasoner(userId);
            log.info("画像 Agent 完成规则推理 userId={} steps={} recs={} 假设={}", userId, result.trace().size(),
                    result.output().getRecommendations().size(),
                    result.output().getHypotheses().stream().map(ProfileHypothesis::getNeed).toList());
        }
        return persist(userId, trigger, result);
    }

    private UserProfile persist(String userId, String trigger, ReasonResult result) {
        ProfileAgentOutput out = result.output();
        UserProfile existing = profileMapper.selectById(userId);
        UserProfile profile = existing == null ? new UserProfile() : existing;
        LocalDateTime now = LocalDateTime.now();
        profile.setUserId(userId);
        profile.setVersion(existing == null || existing.getVersion() == null ? 1 : existing.getVersion() + 1);
        profile.setSummary(limit(out.getSummary(), 500));
        profile.setTags(out.getTags() == null ? new ArrayList<>() : out.getTags());
        profile.setInterests(out.getInterests() == null ? new ArrayList<>() : out.getInterests());
        profile.setBudget(out.getBudget());
        profile.setHypotheses(out.getHypotheses() == null ? new ArrayList<>() : out.getHypotheses());
        profile.setReasoningTrace(result.trace());
        LocalDateTime latestEvent = eventService.latestEventTime(userId);
        profile.setLastActiveAt(latestEvent != null ? latestEvent : (existing == null ? null : existing.getLastActiveAt()));
        profile.setLastReasonedAt(now);
        profile.setTriggerSource(trigger);
        profile.setUpdatedAt(now);
        if (existing == null) {
            profileMapper.insert(profile);
        } else {
            profileMapper.updateById(profile);
        }

        recommendationMapper.delete(Wrappers.<UserRecommendation>lambdaQuery()
                .eq(UserRecommendation::getUserId, userId));
        String batchId = Ids.of("batch");
        int rank = 0;
        for (ProfileCandidate candidate : out.getRecommendations()) {
            UserRecommendation row = new UserRecommendation();
            row.setUserId(userId);
            row.setBatchId(batchId);
            row.setProductId(candidate.getProductId());
            row.setRankOrder(rank++);
            row.setScore(candidate.getScore());
            row.setReason(limit(candidate.getReason(), 500));
            row.setGeneratedAt(now);
            recommendationMapper.insert(row);
        }
        return profile;
    }

    /* ---------------------------------------------------------------- 大模型多轮推理循环 */

    private ReasonResult runLlmReasoner(String userId) throws Exception {
        List<ProfileReasoningStep> trace = new ArrayList<>();
        StringBuilder history = new StringBuilder();
        String priorNote = priorProfileNote(userId);

        for (int step = 1; step <= MAX_LLM_STEPS; step++) {
            String prompt = buildLlmPrompt(userId, step, priorNote, history.toString());
            String raw = aiService.profileAgentChat(prompt);
            if (raw == null || raw.isBlank()) {
                throw new IllegalStateException("大模型未返回内容");
            }
            LlmAction action = parseAction(raw);
            if ("finish".equals(action.getAction())) {
                ProfileAgentOutput output = objectMapper.convertValue(action.getArgs(), ProfileAgentOutput.class);
                List<ProfileCandidate> valid = validateLlmCandidates(userId, output.getRecommendations());
                output.setRecommendations(valid);
                normalizeOutput(userId, output);
                trace.add(new ProfileReasoningStep(trace.size() + 1,
                        action.getThought() == null ? "综合行为证据、需求假设与候选评估，输出最终画像与推荐" : action.getThought(),
                        "finish",
                        Map.of("recommendations", valid.size()),
                        "输出 " + valid.size() + " 件推荐；画像摘要：" + limit(output.getSummary(), 160)));
                return new ReasonResult(output, trace, "llm");
            }
            Object observation = executeAction(userId, action.getAction(), action.getArgs());
            String obsText = limit(safeJson(observation), 1800);
            Map<String, Object> args = action.getArgs() == null ? new LinkedHashMap<>() : action.getArgs();
            trace.add(new ProfileReasoningStep(step, action.getThought(), action.getAction(), args, obsText));
            history.append("第 ").append(step).append(" 步 → 动作 ").append(action.getAction())
                    .append(" 参数 ").append(limit(safeJson(args), 300)).append("\n观测：").append(obsText).append("\n");
        }
        throw new IllegalStateException("超过最大推理步数 " + MAX_LLM_STEPS);
    }

    private String buildLlmPrompt(String userId, int step, String priorNote, String history) {
        User user = userMapper.selectById(userId);
        return "你是校园二手交易平台「谦价」的画像与推荐 Agent「小知」。你不是套模板打标签，而是通过多轮自主推理，"
                + "推断用户当下可能真正需要什么商品，再从平台真实在售库存里挑出最值得推荐的。\n"
                + "当前时间：" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + "\n"
                + "用户：userId=" + userId + "，姓名=" + (user == null ? "未知" : user.getName())
                + "，学院=" + (user == null ? "未知" : user.getCollege()) + "，年级=" + (user == null ? "未知" : user.getGrade()) + "\n"
                + "上次画像（用于增量修正，可能为空）：" + priorNote + "\n\n"
                + "可用工具（每步只调一个，args 为 JSON 对象）：\n"
                + "1. get_user_summary {}：基础资料、收藏/求购/订单/发帖/评论/不感兴趣清单。\n"
                + "2. get_behavior_events {\"days\":60,\"limit\":60}：时间倒序的行为事件（浏览、搜索、点赞、评论、发帖等）。\n"
                + "3. search_products {\"keyword\":\"\",\"category\":\"\",\"priceMin\":0,\"priceMax\":0,\"condition\":\"\",\"campus\":\"\",\"limit\":12}：检索真实在售商品。\n"
                + "4. get_product_detail {\"productId\":\"\"}：查看商品详情、描述与卖家。\n"
                + "5. get_price_benchmark {\"category\":\"\",\"keyword\":\"\"}：同类在售商品均价/中位价，用于判断性价比。\n\n"
                + "推理要求：\n"
                + "- 先观察证据，再提出需求假设：显性需求（求购/收藏/反复浏览/搜索）、关联需求（买了 A 可能还需要 B）、场景需求（处于什么场景里）。\n"
                + "- 主动调工具验证假设；候选不足、价格超出推断预算或只有冷门货时，要修正假设（放宽价格、换关键词、转关联品类），不要直接硬凑。\n"
                + "- 只能推荐观测到的真实在售商品；排除用户自己的、已收藏、已下单、已标记不感兴趣的。\n"
                + "- 推荐 6-12 件，同一品类尽量不超过 2 件，兼顾价格梯度与多样性。\n"
                + "- 当前第 " + step + " 步，最多 " + MAX_LLM_STEPS + " 步。每步只输出一个 JSON，不要 markdown 代码块：\n"
                + "  {\"thought\":\"简短决策依据\",\"action\":\"工具名或finish\",\"args\":{...}}\n"
                + "- 调用 finish 结束，args 结构：\n"
                + "  {\"summary\":\"不超过120字的推理摘要\",\"tags\":[\"3-5个画像标签\"],"
                + "\"interests\":[{\"name\":\"兴趣主题\",\"weight\":0.85,\"evidence\":\"引用的具体行为\"}],"
                + "\"budget\":{\"min\":0,\"max\":0},"
                + "\"hypotheses\":[{\"need\":\"需求假设\",\"type\":\"explicit|associative|scenario\",\"confidence\":0.8,\"reason\":\"推导理由\"}],"
                + "\"recommendations\":[{\"productId\":\"真实商品ID\",\"score\":88,\"reason\":\"内部理由\"}]}\n\n"
                + "已发生的步骤与观测：\n" + (history.isBlank() ? "（尚未调用工具）\n" : history);
    }

    private LlmAction parseAction(String raw) throws Exception {
        String json = extractJson(raw);
        JsonNode node = objectMapper.readTree(json);
        JsonNode argsNode = node.get("args");
        String actionName = "";
        if (node.hasNonNull("action")) {
            actionName = node.get("action").asText().trim();
        } else if (node.hasNonNull("tool")) {
            actionName = node.get("tool").asText().trim();
        } else if (node.has("finish") && node.get("finish").isObject()) {
            actionName = "finish";
            argsNode = node.get("finish");
        } else if (node.has("recommendations") || node.has("summary")) {
            // 模型直接输出了终态画像结构，视为 finish
            actionName = "finish";
            argsNode = node;
        }
        if (actionName.isEmpty()) {
            throw new IllegalStateException("动作缺少 action 字段，模型输出：" + limit(raw, 240));
        }
        LlmAction action = new LlmAction();
        action.setThought(node.hasNonNull("thought") ? node.get("thought").asText() : "");
        action.setAction(actionName);
        if (argsNode != null && argsNode.isObject()) {
            action.setArgs(objectMapper.convertValue(argsNode, new TypeReference<Map<String, Object>>() {
            }));
        } else {
            action.setArgs(new LinkedHashMap<>());
        }
        return action;
    }

    private Object executeAction(String userId, String action, Map<String, Object> args) {
        Map<String, Object> safeArgs = args == null ? Map.of() : args;
        return switch (action) {
            case "get_user_summary" -> toolUserSummary(userId);
            case "get_behavior_events" -> toolBehaviorEvents(userId,
                    intArg(safeArgs, "days", EVENT_WINDOW_DAYS), intArg(safeArgs, "limit", 60));
            case "search_products" -> toolSearchProducts(userId, strArg(safeArgs, "keyword"), strArg(safeArgs, "category"),
                    intArgNullable(safeArgs, "priceMin"), intArgNullable(safeArgs, "priceMax"),
                    strArg(safeArgs, "condition"), strArg(safeArgs, "campus"),
                    intArg(safeArgs, "limit", 12));
            case "get_product_detail" -> toolProductDetail(strArg(safeArgs, "productId"));
            case "get_price_benchmark" -> toolPriceBenchmark(strArg(safeArgs, "category"), strArg(safeArgs, "keyword"));
            default -> Map.of("error", "未知工具：" + action + "，可用工具：get_user_summary / get_behavior_events / "
                    + "search_products / get_product_detail / get_price_benchmark / finish");
        };
    }

    private List<ProfileCandidate> validateLlmCandidates(String userId, List<ProfileCandidate> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            throw new IllegalStateException("模型未输出任何推荐");
        }
        Set<String> excluded = excludedProductIds(userId);
        List<ProfileCandidate> valid = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ProfileCandidate candidate : candidates) {
            if (candidate == null || candidate.getProductId() == null || candidate.getProductId().isBlank()) {
                continue;
            }
            String id = candidate.getProductId().trim();
            if (!seen.add(id) || excluded.contains(id)) {
                continue;
            }
            Product product = productMapper.selectById(id);
            if (product == null || !"on".equals(product.getStatus())) {
                continue;
            }
            candidate.setProductId(id);
            double score = candidate.getScore() == null ? 70 : candidate.getScore();
            if (score > 0 && score <= 1) {
                score = score * 100;
            }
            candidate.setScore(round1(Math.max(0, Math.min(100, score))));
            candidate.setReason(candidate.getReason() == null ? "" : limit(candidate.getReason(), 300));
            valid.add(candidate);
        }
        if (valid.size() < 4) {
            throw new IllegalStateException("有效推荐不足 4 件（" + valid.size() + "）");
        }
        valid.sort(Comparator.comparingDouble(ProfileCandidate::getScore).reversed());
        return valid.size() > MAX_RECS ? new ArrayList<>(valid.subList(0, MAX_RECS)) : valid;
    }

    private void normalizeOutput(String userId, ProfileAgentOutput output) {
        if (output.getSummary() == null || output.getSummary().isBlank()) {
            output.setSummary("近期行为信号有限，Agent 已结合在售库存给出当前最匹配的推荐。");
        }
        output.setSummary(limit(output.getSummary().trim(), 240));

        List<String> tags = new ArrayList<>();
        if (output.getTags() != null) {
            for (String tag : output.getTags()) {
                if (tag != null && !tag.isBlank() && !tags.contains(tag.trim()) && tags.size() < 8) {
                    tags.add(limit(tag.trim(), 16));
                }
            }
        }
        if (tags.isEmpty()) {
            tags.add("探索中");
        }
        output.setTags(tags);

        List<ProfileInterest> interests = new ArrayList<>();
        if (output.getInterests() != null) {
            for (ProfileInterest interest : output.getInterests()) {
                if (interest == null || interest.getName() == null || interest.getName().isBlank()) {
                    continue;
                }
                double weight = interest.getWeight() == null ? 0.6 : interest.getWeight();
                if (weight > 1) {
                    weight = weight / 100.0;
                }
                interest.setName(limit(interest.getName().trim(), 24));
                interest.setWeight(round2(Math.max(0.05, Math.min(1.0, weight))));
                interest.setEvidence(interest.getEvidence() == null ? "" : limit(interest.getEvidence().trim(), 120));
                interests.add(interest);
                if (interests.size() >= 6) {
                    break;
                }
            }
        }
        output.setInterests(interests);

        ProfileBudget budget = output.getBudget();
        if (budget == null) {
            budget = new ProfileBudget();
        }
        int min = budget.getMin() == null ? 0 : Math.max(0, budget.getMin());
        int max = budget.getMax() == null ? 500 : Math.max(0, budget.getMax());
        if (min > max) {
            int temp = min;
            min = max;
            max = temp;
        }
        budget.setMin(min);
        budget.setMax(max);
        output.setBudget(budget);

        List<ProfileHypothesis> hypotheses = new ArrayList<>();
        if (output.getHypotheses() != null) {
            for (ProfileHypothesis hypothesis : output.getHypotheses()) {
                if (hypothesis == null || hypothesis.getNeed() == null || hypothesis.getNeed().isBlank()) {
                    continue;
                }
                hypothesis.setNeed(limit(hypothesis.getNeed().trim(), 80));
                String type = hypothesis.getType() == null ? "explicit" : hypothesis.getType().trim();
                if (!Set.of("explicit", "associative", "scenario").contains(type)) {
                    type = "explicit";
                }
                hypothesis.setType(type);
                double confidence = hypothesis.getConfidence() == null ? 0.6 : hypothesis.getConfidence();
                if (confidence > 1) {
                    confidence = confidence / 100.0;
                }
                hypothesis.setConfidence(round2(Math.max(0.1, Math.min(0.99, confidence))));
                hypothesis.setReason(hypothesis.getReason() == null ? "" : limit(hypothesis.getReason().trim(), 160));
                hypotheses.add(hypothesis);
                if (hypotheses.size() >= 6) {
                    break;
                }
            }
        }
        output.setHypotheses(hypotheses);
    }

    private String priorProfileNote(String userId) {
        UserProfile profile = profileMapper.selectById(userId);
        if (profile == null) {
            return "无（首次推理）";
        }
        StringBuilder text = new StringBuilder();
        text.append("摘要：").append(profile.getSummary() == null ? "" : profile.getSummary());
        text.append("；标签：").append(profile.getTags() == null ? List.of() : profile.getTags());
        if (profile.getHypotheses() != null) {
            text.append("；既有假设：");
            for (ProfileHypothesis hypothesis : profile.getHypotheses()) {
                text.append("[").append(hypothesis.getType()).append("]").append(hypothesis.getNeed())
                        .append("(").append(hypothesis.getConfidence()).append(") ");
            }
        }
        text.append("。请结合新增行为增量修正：保留仍成立的判断，舍弃已被满足或已否定的假设。");
        return limit(text.toString(), 600);
    }

    /* ---------------------------------------------------------------- 工具实现（规则/大模型共用） */

    private Map<String, Object> toolUserSummary(String userId) {
        Map<String, Object> data = new LinkedHashMap<>();
        User user = userMapper.selectById(userId);
        if (user != null) {
            Map<String, Object> brief = new LinkedHashMap<>();
            brief.put("name", user.getName());
            brief.put("college", user.getCollege());
            brief.put("grade", user.getGrade());
            brief.put("credit", user.getCredit());
            data.put("user", brief);
        }
        List<Map<String, Object>> favorites = new ArrayList<>();
        for (Favorite favorite : favoriteMapper.selectList(Wrappers.<Favorite>lambdaQuery()
                .eq(Favorite::getUserId, userId).orderByDesc(Favorite::getCreatedAt).last("limit 30"))) {
            Product product = productMapper.selectById(favorite.getProductId());
            if (product == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("productId", product.getId());
            row.put("title", product.getTitle());
            row.put("category", product.getCategory());
            row.put("price", product.getPrice());
            row.put("time", formatTime(favorite.getCreatedAt()));
            favorites.add(row);
        }
        data.put("favorites", favorites);

        List<Map<String, Object>> orders = new ArrayList<>();
        for (Order order : orderMapper.selectList(Wrappers.<Order>lambdaQuery()
                .eq(Order::getBuyerId, userId).orderByDesc(Order::getCreatedAt).last("limit 20"))) {
            Product product = productMapper.selectById(order.getProductId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("productId", order.getProductId());
            row.put("title", product == null ? "" : product.getTitle());
            row.put("category", product == null ? "" : product.getCategory());
            row.put("price", order.getPrice());
            row.put("status", order.getStatus());
            row.put("time", formatTime(order.getCreatedAt()));
            orders.add(row);
        }
        data.put("orders", orders);

        List<Map<String, Object>> wanted = new ArrayList<>();
        for (Wanted item : wantedMapper.selectList(Wrappers.<Wanted>lambdaQuery()
                .eq(Wanted::getUserId, userId).orderByDesc(Wanted::getCreatedAt).last("limit 20"))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", item.getId());
            row.put("title", item.getTitle());
            row.put("budget", item.getBudget());
            row.put("category", item.getCategory());
            row.put("status", item.getStatus());
            row.put("desc", limit(item.getDescription() == null ? "" : item.getDescription(), 80));
            row.put("time", formatTime(item.getCreatedAt()));
            wanted.add(row);
        }
        data.put("wanted", wanted);

        List<Map<String, Object>> posts = new ArrayList<>();
        for (Post post : postMapper.selectList(Wrappers.<Post>lambdaQuery()
                .eq(Post::getUserId, userId).orderByDesc(Post::getCreatedAt).last("limit 15"))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", post.getId());
            row.put("title", post.getTitle());
            row.put("topic", post.getTopic());
            row.put("body", limit(post.getBody() == null ? "" : post.getBody(), 100));
            row.put("time", formatTime(post.getCreatedAt()));
            posts.add(row);
        }
        data.put("posts", posts);

        List<Map<String, Object>> comments = new ArrayList<>();
        for (PostComment comment : postCommentMapper.selectList(Wrappers.<PostComment>lambdaQuery()
                .eq(PostComment::getUserId, userId).orderByDesc(PostComment::getCreatedAt).last("limit 15"))) {
            Post post = postMapper.selectById(comment.getPostId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("postId", comment.getPostId());
            row.put("postTitle", post == null ? "" : post.getTitle());
            row.put("body", limit(comment.getBody(), 100));
            row.put("time", formatTime(comment.getCreatedAt()));
            comments.add(row);
        }
        data.put("comments", comments);
        data.put("dismissedProductIds", new ArrayList<>(eventService.dismissedProductIds(userId)));
        return data;
    }

    private List<Map<String, Object>> toolBehaviorEvents(String userId, int days, int limit) {
        int safeDays = Math.max(1, Math.min(days, 90));
        int safeLimit = Math.max(1, Math.min(limit, 80));
        List<UserEvent> events = eventService.recent(userId, safeDays, safeLimit);
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, String> titleCache = new LinkedHashMap<>();
        for (UserEvent event : events) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("time", formatTime(event.getCreatedAt()));
            row.put("type", event.getEventType());
            row.put("targetType", event.getTargetType());
            row.put("targetId", event.getTargetId());
            String title = event.getTargetTitle();
            if ((title == null || title.isBlank()) && "product".equals(event.getTargetType())
                    && event.getTargetId() != null && !event.getTargetId().isBlank()) {
                title = titleCache.computeIfAbsent(event.getTargetId(), id -> {
                    Product product = productMapper.selectById(id);
                    return product == null ? "" : product.getTitle();
                });
            }
            if (title != null && !title.isBlank()) {
                row.put("title", limit(title, 60));
            }
            if (event.getContent() != null && !event.getContent().isBlank()) {
                row.put("content", limit(event.getContent(), 80));
            }
            if (event.getDwellMs() != null && event.getDwellMs() > 0) {
                row.put("dwellMs", event.getDwellMs());
            }
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> toolSearchProducts(String userId, String keyword, String category,
                                                         Integer priceMin, Integer priceMax, String condition,
                                                         String campus, int limit) {
        List<Product> products = findProducts(userId, keyword, category, priceMin, priceMax, condition, campus, limit);
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, User> sellers = new LinkedHashMap<>();
        for (Product product : products) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("productId", product.getId());
            row.put("title", product.getTitle());
            row.put("price", product.getPrice());
            row.put("category", product.getCategory());
            row.put("condition", product.getItemCondition());
            row.put("campus", product.getCampus());
            row.put("tags", product.getTags());
            row.put("likes", product.getLikes());
            row.put("views", product.getViews());
            row.put("desc", limit(product.getDescription() == null ? "" : product.getDescription(), 70));
            User seller = sellers.computeIfAbsent(product.getSellerId(), id -> userMapper.selectById(id));
            if (seller != null) {
                row.put("sellerCredit", seller.getCredit());
                row.put("sellerVerified", seller.getVerified());
            }
            rows.add(row);
        }
        return rows;
    }

    private Map<String, Object> toolProductDetail(String productId) {
        Product product = productId == null ? null : productMapper.selectById(productId);
        if (product == null) {
            return Map.of("error", "商品不存在：" + productId);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("productId", product.getId());
        data.put("title", product.getTitle());
        data.put("price", product.getPrice());
        data.put("originalPrice", product.getOriginal());
        data.put("category", product.getCategory());
        data.put("condition", product.getItemCondition());
        data.put("campus", product.getCampus());
        data.put("tags", product.getTags());
        data.put("status", product.getStatus());
        data.put("views", product.getViews());
        data.put("likes", product.getLikes());
        data.put("desc", limit(product.getDescription() == null ? "" : product.getDescription(), 240));
        data.put("createdAt", formatTime(product.getCreatedAt()));
        User seller = userMapper.selectById(product.getSellerId());
        if (seller != null) {
            Map<String, Object> brief = new LinkedHashMap<>();
            brief.put("name", seller.getName());
            brief.put("credit", seller.getCredit());
            brief.put("verified", seller.getVerified());
            brief.put("sold", seller.getSold());
            data.put("seller", brief);
        }
        return data;
    }

    private Map<String, Object> toolPriceBenchmark(String category, String keyword) {
        List<Product> all = productMapper.selectList(Wrappers.<Product>lambdaQuery().eq(Product::getStatus, "on"));
        List<Integer> prices = new ArrayList<>();
        for (Product product : all) {
            if (category != null && !category.isBlank() && !category.equals(product.getCategory())) {
                continue;
            }
            if (keyword != null && !keyword.isBlank() && !matchesKeyword(product, keyword)) {
                continue;
            }
            if (product.getPrice() != null) {
                prices.add(product.getPrice());
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("count", prices.size());
        if (prices.isEmpty()) {
            return data;
        }
        prices.sort(Integer::compareTo);
        double avg = prices.stream().mapToInt(Integer::intValue).average().orElse(0);
        data.put("avg", Math.round(avg));
        data.put("median", prices.get(prices.size() / 2));
        data.put("min", prices.get(0));
        data.put("max", prices.get(prices.size() - 1));
        data.put("p25", prices.get((int) (prices.size() * 0.25)));
        data.put("p75", prices.get(Math.min(prices.size() - 1, (int) (prices.size() * 0.75))));
        return data;
    }

    /* ---------------------------------------------------------------- 商品检索 */

    private List<Product> findProducts(String userId, String keyword, String category, Integer priceMin,
                                       Integer priceMax, String condition, String campus, int limit) {
        List<Product> all = productMapper.selectList(Wrappers.<Product>lambdaQuery()
                .eq(Product::getStatus, "on"));
        String kw = keyword == null ? "" : keyword.trim();
        String compactKw = compact(kw);
        List<Product> matched = new ArrayList<>();
        for (Product product : all) {
            if (product.getSellerId() != null && product.getSellerId().equals(userId)) {
                continue;
            }
            if (category != null && !category.isBlank() && !"全部".equals(category)
                    && !category.equals(product.getCategory())) {
                continue;
            }
            if (condition != null && !condition.isBlank() && !"全部".equals(condition)
                    && !condition.equals(product.getItemCondition())) {
                continue;
            }
            if (campus != null && !campus.isBlank() && !"全部".equals(campus)
                    && !campus.equals(product.getCampus())) {
                continue;
            }
            if (priceMin != null && priceMin > 0 && (product.getPrice() == null || product.getPrice() < priceMin)) {
                continue;
            }
            if (priceMax != null && priceMax > 0 && (product.getPrice() == null || product.getPrice() > priceMax)) {
                continue;
            }
            if (!compactKw.isEmpty() && !matchesKeyword(product, kw)) {
                continue;
            }
            matched.add(product);
        }
        matched.sort((a, b) -> {
            boolean aTitle = !compactKw.isEmpty() && compact(a.getTitle()).contains(compactKw);
            boolean bTitle = !compactKw.isEmpty() && compact(b.getTitle()).contains(compactKw);
            if (aTitle != bTitle) {
                return aTitle ? -1 : 1;
            }
            int likesA = a.getLikes() == null ? 0 : a.getLikes();
            int likesB = b.getLikes() == null ? 0 : b.getLikes();
            return Integer.compare(likesB, likesA);
        });
        return matched.size() > limit ? new ArrayList<>(matched.subList(0, limit)) : matched;
    }

    private boolean matchesKeyword(Product product, String keyword) {
        String compactKw = compact(keyword);
        if (compactKw.isEmpty()) {
            return true;
        }
        String haystack = compact((product.getTitle() == null ? "" : product.getTitle()) + " "
                + (product.getDescription() == null ? "" : product.getDescription()) + " "
                + (product.getTags() == null ? "" : String.join(" ", product.getTags())) + " "
                + (product.getCategory() == null ? "" : product.getCategory()));
        return haystack.contains(compactKw);
    }

    /* ---------------------------------------------------------------- 规则推理器（与大模型同一套工具/状态机） */

    private ReasonResult runRuleReasoner(String userId) {
        List<ProfileReasoningStep> trace = new ArrayList<>();
        Map<String, Product> productCache = new LinkedHashMap<>();

        List<UserEvent> events = eventService.recent(userId, EVENT_WINDOW_DAYS, 300);
        List<Favorite> favorites = favoriteMapper.selectList(Wrappers.<Favorite>lambdaQuery()
                .eq(Favorite::getUserId, userId).orderByDesc(Favorite::getCreatedAt));
        List<Order> orders = orderMapper.selectList(Wrappers.<Order>lambdaQuery()
                .eq(Order::getBuyerId, userId).orderByDesc(Order::getCreatedAt));
        List<Wanted> wantedList = wantedMapper.selectList(Wrappers.<Wanted>lambdaQuery()
                .eq(Wanted::getUserId, userId).orderByDesc(Wanted::getCreatedAt));
        List<Post> posts = postMapper.selectList(Wrappers.<Post>lambdaQuery()
                .eq(Post::getUserId, userId).orderByDesc(Post::getCreatedAt));
        List<PostComment> comments = postCommentMapper.selectList(Wrappers.<PostComment>lambdaQuery()
                .eq(PostComment::getUserId, userId).orderByDesc(PostComment::getCreatedAt));
        List<PostLike> likes = postLikeMapper.selectList(Wrappers.<PostLike>lambdaQuery()
                .eq(PostLike::getUserId, userId).orderByDesc(PostLike::getCreatedAt));
        Set<String> excluded = excludedProductIds(userId);

        addTrace(trace, "读取用户基础信息与收藏、求购、订单、广场内容、不感兴趣清单，整理可验证的证据",
                "get_user_summary", Map.of(),
                "收藏 " + favorites.size() + " 件、求购 " + wantedList.size() + " 条、订单 " + orders.size()
                        + " 笔、发帖 " + posts.size() + " 条、评论 " + comments.size() + " 条、不感兴趣 "
                        + eventService.dismissedProductIds(userId).size() + " 件");

        long viewCount = events.stream().filter(e -> UserEventService.VIEW.equals(e.getEventType())).count();
        long searchCount = events.stream().filter(e -> UserEventService.SEARCH.equals(e.getEventType())).count();
        long dwellCount = events.stream().filter(e -> UserEventService.DWELL.equals(e.getEventType())).count();
        addTrace(trace, "回看近 " + EVENT_WINDOW_DAYS + " 天的行为时间线，区分真实兴趣、短期噪声与已满足需求",
                "get_behavior_events", Map.of("days", EVENT_WINDOW_DAYS, "limit", 300),
                "读取行为事件 " + events.size() + " 条（浏览 " + viewCount + " 次、搜索 " + searchCount
                        + " 次、停留 " + dwellCount + " 次）");

        ScoreBook termBook = new ScoreBook();
        ScoreBook categoryBook = new ScoreBook();
        ScoreBook scenarioBook = new ScoreBook();
        Map<String, Integer> campusCounts = new LinkedHashMap<>();
        Map<String, Integer> conditionCounts = new LinkedHashMap<>();
        List<PriceSample> priceSamples = new ArrayList<>();
        List<WantedSeed> wantedSeeds = new ArrayList<>();

        // 收藏
        for (Favorite favorite : favorites) {
            Product product = loadProduct(productCache, favorite.getProductId());
            if (product == null) {
                continue;
            }
            double weight = 4.5 * decay(favorite.getCreatedAt());
            String proof = "收藏了「" + product.getTitle() + "」";
            addProductSignal(product, weight, proof, termBook, categoryBook, scenarioBook);
            priceSamples.add(new PriceSample(product.getPrice(), 3.0 * decay(favorite.getCreatedAt())));
            campusCounts.merge(product.getCampus(), 1, Integer::sum);
            conditionCounts.merge(product.getItemCondition(), 1, Integer::sum);
        }
        // 订单（未取消视为真实已表达的需求）
        for (Order order : orders) {
            if ("已取消".equals(order.getStatus())) {
                continue;
            }
            Product product = loadProduct(productCache, order.getProductId());
            if (product == null) {
                continue;
            }
            double base = ("已完成".equals(order.getStatus()) || "交易中".equals(order.getStatus())) ? 5.0 : 4.0;
            double weight = base * decay(order.getCreatedAt());
            String proof = "下单了「" + product.getTitle() + "」(" + order.getStatus() + ")";
            addProductSignal(product, weight, proof, termBook, categoryBook, scenarioBook);
            priceSamples.add(new PriceSample(order.getPrice() == null ? product.getPrice() : order.getPrice(),
                    4.0 * decay(order.getCreatedAt())));
            campusCounts.merge(product.getCampus(), 1, Integer::sum);
            conditionCounts.merge(product.getItemCondition(), 1, Integer::sum);
        }
        // 求购
        for (Wanted wanted : wantedList) {
            double statusFactor = "招募中".equals(wanted.getStatus()) ? 4.0 : 2.0;
            double weight = statusFactor * decay(wanted.getCreatedAt());
            String proof = "发布求购「" + wanted.getTitle() + "」";
            String text = (wanted.getTitle() == null ? "" : wanted.getTitle()) + " "
                    + (wanted.getDescription() == null ? "" : wanted.getDescription());
            addTextSignals(text, weight, proof, termBook, categoryBook, scenarioBook);
            if (wanted.getCategory() != null && !wanted.getCategory().isBlank()) {
                categoryBook.add(wanted.getCategory(), weight, proof);
            }
            addScenarioText(text, weight, proof, scenarioBook);
            if (wanted.getBudget() != null && wanted.getBudget() > 0) {
                priceSamples.add(new PriceSample(wanted.getBudget(), 3.5 * decay(wanted.getCreatedAt())));
            }
            String wantedKeyword = primaryTerm(wanted.getTitle());
            wantedSeeds.add(new WantedSeed(wanted, wantedKeyword));
        }
        // 广场发帖
        for (Post post : posts) {
            double weight = 2.5 * decay(post.getCreatedAt());
            String proof = "在广场发帖「" + post.getTitle() + "」";
            String text = (post.getTitle() == null ? "" : post.getTitle()) + " "
                    + (post.getBody() == null ? "" : post.getBody());
            addTextSignals(text, weight, proof, termBook, categoryBook, scenarioBook);
            addScenarioText(text, weight, proof, scenarioBook);
        }
        // 评论
        for (PostComment comment : comments) {
            Post post = comment.getPostId() == null ? null : postMapper.selectById(comment.getPostId());
            double weight = 3.0 * decay(comment.getCreatedAt());
            String proof = "评论了「" + (post == null ? "广场帖子" : post.getTitle()) + "」：" + limit(comment.getBody(), 22);
            String text = (comment.getBody() == null ? "" : comment.getBody()) + " "
                    + (post == null ? "" : post.getTitle() + " " + (post.getBody() == null ? "" : post.getBody()));
            addTextSignals(text, weight, proof, termBook, categoryBook, scenarioBook);
            addScenarioText(text, weight, proof, scenarioBook);
        }
        // 点赞帖子
        for (PostLike like : likes) {
            Post post = like.getPostId() == null ? null : postMapper.selectById(like.getPostId());
            if (post == null) {
                continue;
            }
            double weight = 1.5 * decay(like.getCreatedAt());
            String proof = "点赞了帖子「" + post.getTitle() + "」";
            String text = post.getTitle() + " " + (post.getBody() == null ? "" : post.getBody());
            addTextSignals(text, weight * 0.7, proof, termBook, categoryBook, scenarioBook);
            addScenarioText(text, weight, proof, scenarioBook);
        }
        // 浏览与停留（聚合到商品维度，重复浏览会显著加权）
        Map<String, Double> viewWeight = new LinkedHashMap<>();
        Map<String, Integer> viewTimes = new LinkedHashMap<>();
        Map<String, Double> dwellWeight = new LinkedHashMap<>();
        Map<String, String> searchTerms = new LinkedHashMap<>();
        List<UserEvent> dismissEvents = new ArrayList<>();
        for (UserEvent event : events) {
            String type = event.getEventType();
            double decayFactor = decay(event.getCreatedAt());
            if (UserEventService.VIEW.equals(type) && event.getTargetId() != null && !event.getTargetId().isBlank()) {
                viewWeight.merge(event.getTargetId(), 0.7 * decayFactor, Double::sum);
                viewTimes.merge(event.getTargetId(), 1, Integer::sum);
            } else if (UserEventService.DWELL.equals(type) && event.getTargetId() != null && !event.getTargetId().isBlank()) {
                int dwellMs = event.getDwellMs() == null ? 0 : event.getDwellMs();
                double factor = Math.min(2.0, dwellMs / 30000.0);
                dwellWeight.merge(event.getTargetId(), 0.8 * factor * decayFactor, Double::sum);
            } else if (UserEventService.SEARCH.equals(type) && event.getContent() != null && !event.getContent().isBlank()) {
                String keyword = event.getContent().trim();
                double weight = 2.5 * decayFactor;
                String proof = "搜索「" + keyword + "」";
                addTextSignals(keyword, weight, proof, termBook, categoryBook, scenarioBook);
                addScenarioText(keyword, weight, proof, scenarioBook);
                searchTerms.put(keyword, proof);
            } else if (UserEventService.REC_CLICK.equals(type) && event.getTargetId() != null) {
                Product product = loadProduct(productCache, event.getTargetId());
                if (product != null) {
                    addProductSignal(product, 1.2 * decayFactor, "点击了推荐位「" + product.getTitle() + "」",
                            termBook, categoryBook, scenarioBook);
                }
            } else if (UserEventService.REC_DISMISS.equals(type)) {
                dismissEvents.add(event);
            }
        }
        for (Map.Entry<String, Double> entry : viewWeight.entrySet()) {
            Product product = loadProduct(productCache, entry.getKey());
            if (product == null) {
                continue;
            }
            int times = viewTimes.getOrDefault(entry.getKey(), 1);
            double total = Math.min(5.0, entry.getValue() + dwellWeight.getOrDefault(entry.getKey(), 0.0));
            String proof = "浏览「" + product.getTitle() + "」" + (times > 1 ? " " + times + " 次" : "");
            addProductSignal(product, total, proof, termBook, categoryBook, scenarioBook);
            priceSamples.add(new PriceSample(product.getPrice(), Math.min(2.0, total * 0.4)));
            campusCounts.merge(product.getCampus(), 1, Integer::sum);
        }
        // 不感兴趣：负向信号直接作用于该商品相关主题与品类
        for (UserEvent event : dismissEvents) {
            Product product = loadProduct(productCache, event.getTargetId());
            if (product == null) {
                continue;
            }
            Set<String> terms = extractTerms(product.getTitle() + " "
                    + (product.getTags() == null ? "" : String.join(" ", product.getTags())));
            for (String term : terms) {
                termBook.add(term, -3.0, null);
            }
            categoryBook.add(product.getCategory(), -3.0, null);
            addScenarioText(product.getTitle(), -2.0, null, scenarioBook);
        }

        ProfileBudget budget = estimateBudget(priceSamples);
        String preferredCondition = topKey(conditionCounts);
        Set<String> preferredCampuses = topKeys(campusCounts, 2);

        // 需求假设：显性（求购）→ 显性（高权重主题）→ 关联/场景
        List<RuleHypothesis> hypotheses = new ArrayList<>();
        Set<String> usedTerms = new LinkedHashSet<>();
        int wantedAdded = 0;
        for (WantedSeed seed : wantedSeeds) {
            if (wantedAdded >= 2) {
                break;
            }
            Wanted wanted = seed.wanted();
            if (seed.keyword() != null) {
                usedTerms.add(seed.keyword());
            }
            String keyword = seed.keyword();
            String category = (wanted.getCategory() == null || wanted.getCategory().isBlank())
                    ? (keyword == null ? null : TERM_CATEGORY.get(keyword)) : wanted.getCategory();
            double confidence = "招募中".equals(wanted.getStatus()) ? 0.9 : 0.7;
            hypotheses.add(new RuleHypothesis(keyword, category, wanted.getBudget(), wanted.getTitle(),
                    "explicit", confidence, "用户发布过求购「" + wanted.getTitle() + "」"));
            wantedAdded++;
        }
        int termAdded = 0;
        for (String term : termBook.topKeys(8, 2.0)) {
            if (usedTerms.contains(term) || termAdded >= 2) {
                continue;
            }
            boolean covered = false;
            for (String used : usedTerms) {
                if (used.contains(term) || term.contains(used)) {
                    covered = true;
                    break;
                }
            }
            if (covered) {
                continue;
            }
            double score = termBook.score(term);
            double confidence = clamp(0.55 + score / 25.0, 0.55, 0.9);
            hypotheses.add(new RuleHypothesis(term, TERM_CATEGORY.get(term), null,
                    "想收「" + term + "」相关闲置", "explicit", confidence,
                    "行为证据：" + termBook.evidenceOf(term)));
            usedTerms.add(term);
            termAdded++;
        }
        int assocAdded = 0;
        for (String scenario : scenarioBook.topKeys(3, 1.5)) {
            if (assocAdded >= 2) {
                break;
            }
            List<String> relatedTerms = SCENARIO_TERMS.getOrDefault(scenario, List.of());
            int perScenario = 0;
            for (String term : relatedTerms) {
                if (perScenario >= 2 || assocAdded >= 2) {
                    break;
                }
                if (usedTerms.contains(term)) {
                    continue;
                }
                String category = TERM_CATEGORY.get(term);
                double confidence = clamp(0.5 + scenarioBook.score(scenario) * 0.03, 0.5, 0.78);
                hypotheses.add(new RuleHypothesis(term, category, null,
                        "围绕「" + scenario + "」可能需要「" + term + "」", "associative", confidence,
                        "场景推断（证据：" + scenarioBook.evidenceOf(scenario) + "）：处于「" + scenario + "」场景，可能需要配套物品"));
                usedTerms.add(term);
                perScenario++;
                assocAdded++;
            }
        }
        if (hypotheses.isEmpty()) {
            String topCategory = categoryBook.topKeys(1, 0.5).stream().findFirst().orElse(null);
            if (topCategory != null) {
                hypotheses.add(new RuleHypothesis(null, topCategory, null,
                        "补充「" + topCategory + "」类闲置", "associative", 0.55,
                        "行为指向「" + topCategory + "」品类，但尚未形成明确单品需求"));
            }
        }

        // 证据 → 假设 的可追踪记录
        List<Map<String, Object>> hypothesisBrief = new ArrayList<>();
        for (RuleHypothesis hypothesis : hypotheses) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("need", hypothesis.need());
            item.put("type", hypothesis.type());
            item.put("confidence", round2(hypothesis.confidence()));
            item.put("reason", hypothesis.reason());
            hypothesisBrief.add(item);
        }
        addTrace(trace, "综合收藏、浏览、搜索、求购、广场内容与负反馈，归纳显性需求、关联需求与场景需求",
                "hypothesize", Map.of(), hypothesisBrief.isEmpty() ? "暂未发现明确需求假设" : safeJson(hypothesisBrief));

        // 逐个假设调工具验证候选，候选不足时修正假设再试一次
        Map<String, ScoredProduct> pool = new LinkedHashMap<>();
        if (!hypotheses.isEmpty()) {
            for (RuleHypothesis hypothesis : hypotheses) {
                int priceMax = hypothesis.budgetCap() != null && hypothesis.budgetCap() > 0
                        ? (int) Math.round(hypothesis.budgetCap() * 1.3)
                        : budget.getMax();
                List<Product> candidates = findProducts(userId, hypothesis.keyword(), hypothesis.category(),
                        null, priceMax > 0 ? priceMax : null, null, null, 20);
                Map<String, Object> args = new LinkedHashMap<>();
                args.put("keyword", hypothesis.keyword() == null ? "" : hypothesis.keyword());
                args.put("category", hypothesis.category() == null ? "" : hypothesis.category());
                args.put("priceMax", priceMax);
                if (candidates.size() < 2) {
                    int widenedMax = priceMax > 0 ? (int) Math.round(priceMax * 1.6) : 0;
                    List<Product> wide = findProducts(userId, hypothesis.keyword(), hypothesis.category(), null,
                            widenedMax > 0 ? widenedMax : null, null, null, 20);
                    if (wide.isEmpty() && hypothesis.keyword() != null) {
                        wide = findProducts(userId, null, hypothesis.category(), null,
                                widenedMax > 0 ? widenedMax : null, null, null, 20);
                    }
                    if (wide.isEmpty()) {
                        wide = findProducts(userId, hypothesis.keyword(), null, null,
                                widenedMax > 0 ? widenedMax : null, null, null, 20);
                    }
                    Map<String, Object> revised = new LinkedHashMap<>();
                    revised.put("keyword", hypothesis.keyword() == null ? "" : hypothesis.keyword());
                    revised.put("category", hypothesis.category() == null ? "" : hypothesis.category());
                    revised.put("priceMax", widenedMax);
                    addTrace(trace, "假设「" + hypothesis.need() + "」在预算与关键词下候选不足（" + candidates.size()
                                    + " 件），修正假设：放宽价格并扩大检索范围后再验证",
                            "search_products", revised,
                            "放宽后找到 " + wide.size() + " 件候选" + previewTitles(wide));
                    if (wide.size() >= candidates.size()) {
                        candidates = wide;
                    }
                }
                addTrace(trace, "调用库存检索验证假设「" + hypothesis.need() + "」(" + hypothesis.type() + ")",
                        "search_products", args,
                        "找到 " + candidates.size() + " 件在售候选" + previewTitles(candidates));
                for (Product product : candidates) {
                    if (excluded.contains(product.getId())) {
                        continue;
                    }
                    double score = scoreProduct(product, hypothesis, budget, preferredCondition, preferredCampuses);
                    String reason = buildReason(product, hypothesis, budget, preferredCondition, preferredCampuses);
                    ScoredProduct existing = pool.get(product.getId());
                    if (existing == null || score > existing.score()) {
                        pool.put(product.getId(), new ScoredProduct(product, score, reason, hypothesis.need()));
                    }
                }
            }
        }

        // 排序 + 多样性：先保证每个品类不超过 2 件，候选不足时逐步放宽品类上限
        List<ScoredProduct> sorted = new ArrayList<>(pool.values());
        sorted.sort(Comparator.comparingDouble(ScoredProduct::score).reversed());
        List<ScoredProduct> chosen = new ArrayList<>();
        Set<String> chosenIds = new HashSet<>();
        Map<String, Integer> categoryPicked = new LinkedHashMap<>();
        for (int maxPerCategory : new int[]{2, 3, 5}) {
            for (ScoredProduct candidate : sorted) {
                if (chosen.size() >= MAX_RECS) {
                    break;
                }
                String id = candidate.product().getId();
                if (chosenIds.contains(id)) {
                    continue;
                }
                String category = candidate.product().getCategory();
                if (categoryPicked.getOrDefault(category, 0) >= maxPerCategory) {
                    continue;
                }
                chosen.add(candidate);
                chosenIds.add(id);
                categoryPicked.merge(category, 1, Integer::sum);
            }
            if (chosen.size() >= MAX_RECS) {
                break;
            }
        }
        // 候选不足 4 件时用平台热门在售补充（冷启动 / 窄需求兜底）
        if (chosen.size() < 4 || hypotheses.isEmpty()) {
            List<Product> hot = productMapper.selectList(Wrappers.<Product>lambdaQuery()
                    .eq(Product::getStatus, "on").orderByDesc(Product::getLikes).last("limit 80"));
            for (ScoredProduct item : chosen) {
                chosenIds.add(item.product().getId());
            }
            for (Product product : hot) {
                if (chosen.size() >= (hypotheses.isEmpty() ? MAX_RECS : 12)) {
                    break;
                }
                if (excluded.contains(product.getId()) || chosenIds.contains(product.getId())) {
                    continue;
                }
                if (hypotheses.isEmpty()) {
                    chosen.add(new ScoredProduct(product, 60.0 - chosen.size(), "行为信号不足，按平台热度探索推荐", "热门探索"));
                    chosenIds.add(product.getId());
                } else {
                    chosen.add(new ScoredProduct(product, 35.0, "作为补充探索的热门闲置", "热门探索"));
                    chosenIds.add(product.getId());
                }
                if (chosen.size() >= MAX_RECS) {
                    break;
                }
            }
        }

        addTrace(trace, "综合价格匹配、成色/校区偏好、卖家信用、热度新鲜度与品类多样性，完成最终排序并提交推荐",
                "finish", Map.of("count", chosen.size()),
                "输出 " + chosen.size() + " 件推荐" + previewTitles(chosen.stream().map(ScoredProduct::product).toList()));

        ProfileAgentOutput output = new ProfileAgentOutput();
        output.setRecommendations(chosen.stream().map(item -> {
            ProfileCandidate candidate = new ProfileCandidate();
            candidate.setProductId(item.product().getId());
            candidate.setScore(round1(item.score()));
            candidate.setReason(limit(item.reason(), 240));
            return candidate;
        }).toList());
        output.setBudget(budget);
        output.setHypotheses(hypotheses.stream().map(hypothesis -> {
            ProfileHypothesis item = new ProfileHypothesis();
            item.setNeed(hypothesis.need());
            item.setType(hypothesis.type());
            item.setConfidence(round2(hypothesis.confidence()));
            item.setReason(hypothesis.reason());
            return item;
        }).toList());
        output.setSummary(buildSummary(userId, scenarioBook, termBook, budget, hypotheses, preferredCondition,
                preferredCampuses, chosen));
        output.setTags(buildTags(scenarioBook, termBook, categoryBook, hypotheses));
        output.setInterests(buildInterests(termBook, categoryBook));
        normalizeOutput(userId, output);
        return new ReasonResult(output, trace, "rule");
    }

    private void addProductSignal(Product product, double weight, String proof, ScoreBook termBook,
                                  ScoreBook categoryBook, ScoreBook scenarioBook) {
        if (product == null || weight == 0) {
            return;
        }
        if (product.getCategory() != null) {
            categoryBook.add(product.getCategory(), weight, proof);
        }
        String text = (product.getTitle() == null ? "" : product.getTitle()) + " "
                + (product.getTags() == null ? "" : String.join(" ", product.getTags())) + " "
                + (product.getDescription() == null ? "" : product.getDescription());
        addTextSignals(text, weight, proof, termBook, categoryBook, scenarioBook);
        addScenarioText(text, weight, proof, scenarioBook);
        if (product.getCategory() != null) {
            String defaultScenario = CATEGORY_SCENARIO.get(product.getCategory());
            if (defaultScenario != null) {
                scenarioBook.add(defaultScenario, weight * 0.25, proof);
            }
        }
    }

    private void addTextSignals(String text, double weight, String proof, ScoreBook termBook,
                                ScoreBook categoryBook, ScoreBook scenarioBook) {
        if (text == null || text.isBlank()) {
            return;
        }
        Set<String> terms = extractTerms(text);
        for (String term : terms) {
            termBook.add(term, weight, proof);
            String category = TERM_CATEGORY.get(term);
            if (category != null) {
                categoryBook.add(category, weight * 0.5, proof);
            }
        }
    }

    private void addScenarioText(String text, double weight, String proof, ScoreBook scenarioBook) {
        if (text == null || text.isBlank()) {
            return;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, List<String>> entry : SCENARIO_HINTS.entrySet()) {
            for (String hint : entry.getValue()) {
                if (lower.contains(hint.toLowerCase(Locale.ROOT))) {
                    scenarioBook.add(entry.getKey(), weight, proof);
                    break;
                }
            }
        }
    }

    private Set<String> extractTerms(String text) {
        Set<String> result = new LinkedHashSet<>();
        if (text == null || text.isBlank()) {
            return result;
        }
        for (String term : TERM_CATEGORY.keySet()) {
            if (text.contains(term)) {
                boolean covered = false;
                for (String existing : result) {
                    if (existing.contains(term)) {
                        covered = true;
                        break;
                    }
                }
                if (!covered) {
                    result.add(term);
                }
            }
        }
        return result;
    }

    private String primaryTerm(String text) {
        Set<String> terms = extractTerms(text);
        String best = null;
        for (String term : terms) {
            if (best == null || term.length() > best.length()) {
                best = term;
            }
        }
        return best;
    }

    private ProfileBudget estimateBudget(List<PriceSample> samples) {
        ProfileBudget budget = new ProfileBudget();
        if (samples == null || samples.isEmpty()) {
            budget.setMin(50);
            budget.setMax(500);
            return budget;
        }
        List<PriceSample> valid = new ArrayList<>();
        for (PriceSample sample : samples) {
            if (sample.price() != null && sample.price() > 0 && sample.weight() > 0) {
                valid.add(sample);
            }
        }
        if (valid.isEmpty()) {
            budget.setMin(50);
            budget.setMax(500);
            return budget;
        }
        valid.sort(Comparator.comparingInt(PriceSample::price));
        double total = valid.stream().mapToDouble(PriceSample::weight).sum();
        int q25 = weightedQuantile(valid, total, 0.25);
        int q75 = weightedQuantile(valid, total, 0.75);
        int min = Math.max(0, (int) Math.round(q25 * 0.75 / 10.0) * 10);
        int max = (int) Math.round(q75 * 1.35 / 10.0) * 10;
        if (max < 50) {
            max = 50;
        }
        if (min > max) {
            min = Math.max(0, (int) Math.round(max * 0.5 / 10.0) * 10);
        }
        budget.setMin(min);
        budget.setMax(max);
        return budget;
    }

    private int weightedQuantile(List<PriceSample> sorted, double totalWeight, double quantile) {
        double target = totalWeight * quantile;
        double acc = 0;
        for (PriceSample sample : sorted) {
            acc += sample.weight();
            if (acc >= target) {
                return sample.price();
            }
        }
        return sorted.get(sorted.size() - 1).price();
    }

    private double scoreProduct(Product product, RuleHypothesis hypothesis, ProfileBudget budget,
                                String preferredCondition, Set<String> preferredCampuses) {
        double score = 46;
        String compactKw = compact(hypothesis.keyword() == null ? "" : hypothesis.keyword());
        boolean keywordHit = !compactKw.isEmpty() && matchesKeyword(product, hypothesis.keyword());
        if (!compactKw.isEmpty()) {
            if (keywordHit) {
                score += 26;
            } else if (hypothesis.category() != null && hypothesis.category().equals(product.getCategory())) {
                score += 8;
            }
        }
        if (hypothesis.category() != null && hypothesis.category().equals(product.getCategory())) {
            score += 6;
        }
        int price = product.getPrice() == null ? 0 : product.getPrice();
        if (price >= budget.getMin() && price <= budget.getMax()) {
            score += 14;
        } else if (price < budget.getMin()) {
            score += 7;
        } else {
            score -= Math.min(22, (price - budget.getMax()) * 26.0 / Math.max(100, budget.getMax()));
        }
        if (hypothesis.budgetCap() != null && hypothesis.budgetCap() > 0) {
            if (price <= hypothesis.budgetCap()) {
                score += 10;
            } else if (price <= hypothesis.budgetCap() * 1.2) {
                score += 2;
            } else {
                score -= 14;
            }
        }
        if (preferredCondition != null && preferredCondition.equals(product.getItemCondition())) {
            score += 4;
        }
        if (product.getCampus() != null && preferredCampuses.contains(product.getCampus())) {
            score += 4;
        }
        User seller = product.getSellerId() == null ? null : userMapper.selectById(product.getSellerId());
        if (seller != null) {
            if (Boolean.TRUE.equals(seller.getVerified())) {
                score += 3;
            }
            int credit = seller.getCredit() == null ? 0 : seller.getCredit();
            if (credit >= 95) {
                score += 3;
            } else if (credit >= 90) {
                score += 1;
            }
        }
        int likes = product.getLikes() == null ? 0 : product.getLikes();
        score += Math.min(4, likes / 12.0);
        if (product.getCreatedAt() != null) {
            long days = Duration.between(product.getCreatedAt(), LocalDateTime.now()).toDays();
            if (days <= 14) {
                score += 4;
            } else if (days <= 30) {
                score += 2;
            }
        }
        score += (hypothesis.confidence() - 0.7) * 8;
        return Math.max(0, Math.min(100, score));
    }

    private String buildReason(Product product, RuleHypothesis hypothesis, ProfileBudget budget,
                               String preferredCondition, Set<String> preferredCampuses) {
        StringBuilder reason = new StringBuilder();
        reason.append(hypothesis.type().equals("explicit") ? "显性需求" :
                hypothesis.type().equals("scenario") ? "场景需求" : "关联需求");
        reason.append("「").append(hypothesis.need()).append("」");
        if (hypothesis.keyword() != null && matchesKeyword(product, hypothesis.keyword())) {
            reason.append("；命中「").append(hypothesis.keyword()).append("」");
        } else if (hypothesis.category() != null && hypothesis.category().equals(product.getCategory())) {
            reason.append("；属于「").append(product.getCategory()).append("」品类");
        }
        int price = product.getPrice() == null ? 0 : product.getPrice();
        if (price >= budget.getMin() && price <= budget.getMax()) {
            reason.append("；价格 ¥").append(price).append(" 落在预算带内");
        } else if (price > budget.getMax()) {
            reason.append("；价格 ¥").append(price).append(" 略高于预算带");
        } else {
            reason.append("；价格 ¥").append(price).append(" 低于预算带，性价比高");
        }
        if (preferredCondition != null && preferredCondition.equals(product.getItemCondition())) {
            reason.append("；成色符合偏好");
        }
        if (product.getCampus() != null && preferredCampuses.contains(product.getCampus())) {
            reason.append("；").append(product.getCampus()).append("面交方便");
        }
        return reason.toString();
    }

    private String buildSummary(String userId, ScoreBook scenarioBook, ScoreBook termBook, ProfileBudget budget,
                                List<RuleHypothesis> hypotheses, String preferredCondition,
                                Set<String> preferredCampuses, List<ScoredProduct> chosen) {
        if (hypotheses.isEmpty()) {
            return "暂时还没有足够的行为信号，先为你挑选平台热门好物；随着浏览、收藏、评论与交易，推荐会越来越贴合你的需求。";
        }
        StringBuilder summary = new StringBuilder("近 " + EVENT_WINDOW_DAYS + " 天行为显示：");
        List<String> scenarios = scenarioBook.topKeys(2, 1.0);
        if (!scenarios.isEmpty()) {
            summary.append("用户处于「").append(String.join("」「", scenarios)).append("」相关场景，");
        }
        List<String> terms = termBook.topKeys(4, 1.5);
        if (!terms.isEmpty()) {
            summary.append("关注主题集中在 ").append(String.join("、", terms)).append("；");
        }
        List<String> needs = hypotheses.stream().limit(2).map(RuleHypothesis::need).toList();
        summary.append("推断当前主要想解决：").append(String.join("、", needs)).append("；");
        summary.append("预算带约 ¥").append(budget.getMin()).append("–").append(budget.getMax());
        if (preferredCondition != null && !preferredCondition.isBlank()) {
            summary.append("，偏好").append(preferredCondition);
        }
        if (!preferredCampuses.isEmpty()) {
            summary.append("，常在").append(String.join("/", preferredCampuses)).append("面交");
        }
        summary.append("。已从在售库存中筛出 ").append(chosen.size()).append(" 件匹配商品。");
        return limit(summary.toString(), 240);
    }

    private List<String> buildTags(ScoreBook scenarioBook, ScoreBook termBook, ScoreBook categoryBook,
                                   List<RuleHypothesis> hypotheses) {
        List<String> tags = new ArrayList<>();
        for (String scenario : scenarioBook.topKeys(2, 1.0)) {
            if (!tags.contains(scenario)) {
                tags.add(scenario);
            }
        }
        for (String term : termBook.topKeys(3, 1.5)) {
            if (tags.size() >= 4) {
                break;
            }
            if (!tags.contains(term)) {
                tags.add(term);
            }
        }
        if (tags.size() < 3) {
            for (String category : categoryBook.topKeys(2, 0.5)) {
                if (!tags.contains(category)) {
                    tags.add(category);
                }
            }
        }
        if (tags.isEmpty()) {
            tags.add("探索中");
        }
        return tags.size() > 5 ? new ArrayList<>(tags.subList(0, 5)) : tags;
    }

    private List<ProfileInterest> buildInterests(ScoreBook termBook, ScoreBook categoryBook) {
        List<ProfileInterest> interests = new ArrayList<>();
        List<String> terms = termBook.topKeys(6, 1.0);
        double maxScore = 0;
        for (String term : terms) {
            maxScore = Math.max(maxScore, termBook.score(term));
        }
        for (String term : terms) {
            ProfileInterest interest = new ProfileInterest();
            interest.setName(term);
            interest.setWeight(round2(clamp(termBook.score(term) / Math.max(1.0, maxScore), 0.2, 1.0)));
            interest.setEvidence(limit(termBook.evidenceOf(term), 120));
            interests.add(interest);
        }
        if (interests.size() < 4) {
            List<String> categories = categoryBook.topKeys(3, 1.0);
            double maxCat = 0;
            for (String category : categories) {
                maxCat = Math.max(maxCat, categoryBook.score(category));
            }
            for (String category : categories) {
                if (interests.size() >= 6) {
                    break;
                }
                boolean exists = interests.stream().anyMatch(item -> category.equals(item.getName()));
                if (exists) {
                    continue;
                }
                ProfileInterest interest = new ProfileInterest();
                interest.setName(category);
                interest.setWeight(round2(clamp(categoryBook.score(category) / Math.max(1.0, maxCat) * 0.8, 0.2, 0.9)));
                interest.setEvidence(limit(categoryBook.evidenceOf(category), 120));
                interests.add(interest);
            }
        }
        return interests;
    }

    /* ---------------------------------------------------------------- 小工具 */

    private Product loadProduct(Map<String, Product> cache, String productId) {
        if (productId == null || productId.isBlank()) {
            return null;
        }
        if (cache.containsKey(productId)) {
            return cache.get(productId);
        }
        Product product = productMapper.selectById(productId);
        cache.put(productId, product);
        return product;
    }

    private double decay(LocalDateTime time) {
        if (time == null) {
            return 0.8;
        }
        long days = Duration.between(time, LocalDateTime.now()).toDays();
        if (days < 0) {
            days = 0;
        }
        return Math.max(0.3, 1.0 - days / (double) EVENT_WINDOW_DAYS);
    }

    private String topKey(Map<String, Integer> counts) {
        String best = null;
        int max = 0;
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getKey() != null && entry.getValue() > max) {
                max = entry.getValue();
                best = entry.getKey();
            }
        }
        return best;
    }

    private Set<String> topKeys(Map<String, Integer> counts, int limit) {
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(counts.entrySet());
        entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        Set<String> result = new LinkedHashSet<>();
        for (Map.Entry<String, Integer> entry : entries) {
            if (result.size() >= limit) {
                break;
            }
            if (entry.getKey() != null) {
                result.add(entry.getKey());
            }
        }
        return result;
    }

    private void addTrace(List<ProfileReasoningStep> trace, String thought, String action,
                          Map<String, Object> args, String observation) {
        trace.add(new ProfileReasoningStep(trace.size() + 1, thought, action,
                args == null ? new LinkedHashMap<>() : args, limit(observation, 1600)));
    }

    private String previewTitles(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return "";
        }
        List<String> titles = new ArrayList<>();
        for (Product product : products) {
            if (titles.size() >= 3) {
                break;
            }
            titles.add(product.getTitle());
        }
        return "（" + String.join("、", titles) + (products.size() > 3 ? " 等" : "") + "）";
    }

    private String compact(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private String formatTime(LocalDateTime time) {
        return time == null ? "" : time.format(SHORT_TIME);
    }

    private String safeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return String.valueOf(value);
        }
    }

    private String extractJson(String raw) {
        String text = raw.trim();
        if (text.startsWith("```")) {
            int newline = text.indexOf('\n');
            if (newline > 0) {
                text = text.substring(newline + 1);
            }
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3);
            }
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            text = text.substring(start, end + 1);
        }
        return text.trim();
    }

    private String strArg(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null ? null : String.valueOf(value).trim();
    }

    private int intArg(Map<String, Object> args, String key, int fallback) {
        Integer value = intArgNullable(args, key);
        return value == null ? fallback : value;
    }

    private Integer intArgNullable(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private String limit(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        return text.length() > max ? text.substring(0, max) : text;
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private record ReasonResult(ProfileAgentOutput output, List<ProfileReasoningStep> trace, String engine) {
    }

    private record PriceSample(Integer price, double weight) {
    }

    private record WantedSeed(Wanted wanted, String keyword) {
    }

    private record ScoredProduct(Product product, double score, String reason, String need) {
    }

    private record RuleHypothesis(String keyword, String category, Integer budgetCap, String need,
                                  String type, double confidence, String reason) {
    }

    /** 带证据的主题计分册 */
    private static class ScoreBook {

        private final Map<String, Double> scores = new LinkedHashMap<>();
        private final Map<String, String> evidence = new LinkedHashMap<>();
        private final Map<String, Double> evidenceWeight = new LinkedHashMap<>();

        void add(String key, double weight, String proof) {
            if (key == null || key.isBlank()) {
                return;
            }
            scores.merge(key, weight, Double::sum);
            double abs = Math.abs(weight);
            if (proof != null && !proof.isBlank() && abs > evidenceWeight.getOrDefault(key, 0.0)) {
                evidence.put(key, proof);
                evidenceWeight.put(key, abs);
            }
        }

        double score(String key) {
            return scores.getOrDefault(key, 0.0);
        }

        String evidenceOf(String key) {
            return evidence.getOrDefault(key, "多类行为指向该主题");
        }

        List<String> topKeys(int n, double minScore) {
            List<Map.Entry<String, Double>> entries = new ArrayList<>(scores.entrySet());
            entries.removeIf(entry -> entry.getValue() < minScore);
            entries.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
            List<String> result = new ArrayList<>();
            for (Map.Entry<String, Double> entry : entries) {
                if (result.size() >= n) {
                    break;
                }
                result.add(entry.getKey());
            }
            return result;
        }
    }
}
