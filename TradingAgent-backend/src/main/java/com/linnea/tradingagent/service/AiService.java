package com.linnea.tradingagent.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linnea.tradingagent.config.AppProperties;
import com.linnea.tradingagent.dto.AiModerationResult;
import com.linnea.tradingagent.dto.AiParsedRequirement;
import com.linnea.tradingagent.dto.AiRiskAssessment;
import com.linnea.tradingagent.dto.ClarifyQuestion;
import com.linnea.tradingagent.dto.Requirement;
import com.linnea.tradingagent.dto.WantedDraft;
import com.linnea.tradingagent.entity.Product;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;

/**
 * LangChain4j 接入层：有 API Key 时调用大模型理解需求 / 生成议价话术；
 * 没有 Key 或调用失败时降级为本地规则引擎，保证演示链路始终可用。
 */
@Service
public class AiService {

    private static final Logger log = LoggerFactory.getLogger(AiService.class);

    private static final Map<String, String> CATEGORY_HINTS = new HashMap<>();
    private static final Map<String, String> ITEM_NAMES = new HashMap<>();

    static {
        CATEGORY_HINTS.put("显示器", "数码");
        CATEGORY_HINTS.put("屏幕", "数码");
        CATEGORY_HINTS.put("键盘", "数码");
        CATEGORY_HINTS.put("鼠标", "数码");
        CATEGORY_HINTS.put("耳机", "数码");
        CATEGORY_HINTS.put("手机", "数码");
        CATEGORY_HINTS.put("电脑", "数码");
        CATEGORY_HINTS.put("相机", "数码");
        CATEGORY_HINTS.put("平板", "数码");
        CATEGORY_HINTS.put("投影", "数码");
        CATEGORY_HINTS.put("书", "书籍");
        CATEGORY_HINTS.put("教材", "书籍");
        CATEGORY_HINTS.put("考研", "书籍");
        CATEGORY_HINTS.put("真题", "书籍");
        CATEGORY_HINTS.put("笔记", "书籍");
        CATEGORY_HINTS.put("衣", "服饰");
        CATEGORY_HINTS.put("鞋", "服饰");
        CATEGORY_HINTS.put("外套", "服饰");
        CATEGORY_HINTS.put("自行车", "运动");
        CATEGORY_HINTS.put("滑板", "运动");
        CATEGORY_HINTS.put("球拍", "运动");
        CATEGORY_HINTS.put("哑铃", "运动");
        CATEGORY_HINTS.put("瑜伽", "运动");
        CATEGORY_HINTS.put("帐篷", "户外");
        CATEGORY_HINTS.put("台灯", "生活");
        CATEGORY_HINTS.put("锅", "生活");
        CATEGORY_HINTS.put("水壶", "生活");
        CATEGORY_HINTS.put("收纳", "生活");
        CATEGORY_HINTS.put("风扇", "生活");
        CATEGORY_HINTS.put("吉他", "乐器");
        CATEGORY_HINTS.put("化妆", "美妆");

        ITEM_NAMES.put("显示器", "显示器");
        ITEM_NAMES.put("键盘", "机械键盘");
        ITEM_NAMES.put("投影", "投影仪");
        ITEM_NAMES.put("教材", "教材");
        ITEM_NAMES.put("自行车", "自行车");
        ITEM_NAMES.put("耳机", "耳机");
        ITEM_NAMES.put("手机", "手机");
        ITEM_NAMES.put("平板", "平板");
        ITEM_NAMES.put("相机", "相机");
        ITEM_NAMES.put("帐篷", "帐篷");
    }

    private final AppProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final ChatModel chatModel;

    public AiService(AppProperties properties) {
        this.properties = properties;
        String apiKey = properties.getAi().getApiKey();
        if (apiKey != null && !apiKey.isBlank() && !"sk-xxx".equals(apiKey)) {
            this.chatModel = OpenAiChatModel.builder()
                    .baseUrl(properties.getAi().getBaseUrl())
                    .apiKey(apiKey)
                    .modelName(properties.getAi().getModel())
                    .timeout(Duration.ofSeconds(properties.getAi().getTimeoutSeconds()))
                    .temperature(0.4)
                    .build();
            log.info("LangChain4j 已启用：model={}, baseUrl={}", properties.getAi().getModel(),
                    properties.getAi().getBaseUrl());
        } else {
            this.chatModel = null;
            log.info("未配置 OPENAI_API_KEY，Agent 使用本地规则/模拟引擎");
        }
    }

    public boolean enabled() {
        return chatModel != null;
    }

    /** 画像 Agent 推理循环：由模型输出下一步动作 JSON，解析与校验由 ProfileAgentService 负责 */
    public String profileAgentChat(String prompt) {
        if (chatModel == null) {
            return null;
        }
        try {
            String answer = chatModel.chat(prompt);
            return answer == null || answer.isBlank() ? null : answer.trim();
        } catch (Exception ex) {
            log.warn("LLM 画像推理失败：{}", ex.getMessage());
            return null;
        }
    }

    public AiParsedRequirement parseRequirement(String rawInput, List<Product> catalog) {
        if (chatModel != null) {
            try {
                AiParsedRequirement parsed = parseWithModel(rawInput, catalog);
                if (parsed != null) {
                    normalize(parsed, rawInput);
                    return parsed;
                }
            } catch (Exception ex) {
                log.warn("LLM 需求解析失败，降级为规则解析：{}", ex.getMessage());
            }
        }
        return ruleParse(rawInput);
    }

    private static final List<String> WANTED_CATEGORIES = List.of("数码", "书籍", "生活", "运动", "乐器", "美妆", "户外", "服饰");
    private static final List<String> WANTED_DEADLINES = List.of("三天内", "一周内", "两周内", "不着急");

    /** 在售商品找不到时，由 Agent 起草一条求购信息（优先大模型，失败降级为规则模板） */
    public WantedDraft draftWanted(String rawInput, String itemName, int budget, String category,
                                   String deadline, List<Requirement> needs) {
        WantedDraft draft = null;
        if (chatModel != null) {
            try {
                draft = draftWantedWithModel(rawInput, itemName, budget, category, deadline, needs);
            } catch (Exception ex) {
                log.warn("LLM 求购草稿生成失败，降级为规则模板：{}", ex.getMessage());
            }
        }
        if (draft == null) {
            draft = new WantedDraft();
        }
        normalizeWantedDraft(draft, rawInput, itemName, budget, category, deadline, needs);
        return draft;
    }

    private WantedDraft draftWantedWithModel(String rawInput, String itemName, int budget, String category,
                                             String deadline, List<Requirement> needs) throws Exception {
        StringBuilder needText = new StringBuilder();
        if (needs != null) {
            for (Requirement need : needs) {
                if (needText.length() > 0) {
                    needText.append("；");
                }
                needText.append(need.getLabel()).append("：").append(need.getValue());
            }
        }
        String prompt = "你是校园二手平台「谦价」的求购信息起草助手。小谦在在售商品里没有找到用户想买的东西，"
                + "需要根据用户需求起草一条求购信息，供用户确认后发布。\n"
                + "用户原话：" + rawInput + "\n"
                + "识别到的物品：" + itemName + "\n"
                + "预算：" + budget + " 元\n"
                + "期望期限：" + deadline + "\n"
                + "品类：" + category + "\n"
                + "需求要点：" + needText + "\n"
                + "请只输出 JSON，不要输出 markdown 代码块，结构："
                + "{\"title\":\"简洁标题\",\"budget\":整数,\"desc\":\"求购描述\","
                + "\"category\":\"数码|书籍|生活|运动|乐器|美妆|户外|服饰\","
                + "\"deadline\":\"三天内|一周内|两周内|不着急\"}\n"
                + "要求：title 不超过 30 字，要包含物品名称；desc 80-160 字，说明想收的物品、可接受的成色/型号、"
                + "预算与校内面交偏好，语气自然；不要出现微信、转账等站外交易词；"
                + "category 与 deadline 必须从给定选项中选一个。";
        String answer = chatModel.chat(prompt);
        if (answer == null || answer.isBlank()) {
            return null;
        }
        return objectMapper.readValue(stripFences(answer), WantedDraft.class);
    }

    private void normalizeWantedDraft(WantedDraft draft, String rawInput, String itemName, int budget,
                                      String category, String deadline, List<Requirement> needs) {
        String item = itemName == null ? "" : itemName.trim();
        if (item.isBlank() || "闲置物品".equals(item)) {
            item = firstClause(rawInput);
        }
        String title = draft.getTitle() == null ? "" : draft.getTitle().trim();
        if (title.isBlank()) {
            title = "求购 " + item;
        }
        draft.setTitle(title.length() > 30 ? title.substring(0, 30) : title);

        if (draft.getBudget() == null || draft.getBudget() <= 0) {
            draft.setBudget(Math.max(1, budget));
        }

        String desc = draft.getDesc() == null ? "" : draft.getDesc().trim();
        if (desc.isBlank()) {
            StringBuilder text = new StringBuilder("最近想收「").append(item).append("」，但在售商品里暂时没有找到合适的货源，")
                    .append("希望通过求购遇到有货的同学。预算 ").append(budget).append(" 元左右");
            if (needs != null) {
                for (Requirement need : needs) {
                    if (List.of("condition", "item", "time").contains(need.getKey())
                            && need.getValue() != null && !need.getValue().isBlank()
                            && !need.getValue().contains(item)) {
                        text.append("，").append(need.getLabel()).append("：").append(need.getValue());
                    }
                }
            }
            text.append("。优先校内面交，可以当面验货。");
            desc = text.toString();
        }
        draft.setDesc(desc.length() > 300 ? desc.substring(0, 300) : desc);

        String cat = draft.getCategory() == null ? "" : draft.getCategory().trim();
        if (!WANTED_CATEGORIES.contains(cat)) {
            cat = WANTED_CATEGORIES.contains(category) ? category : "数码";
        }
        draft.setCategory(cat);

        String dl = draft.getDeadline() == null ? "" : draft.getDeadline().trim();
        if (!WANTED_DEADLINES.contains(dl)) {
            String taskDeadline = deadline == null ? "" : deadline;
            if (taskDeadline.contains("今天") || taskDeadline.contains("明天")) {
                dl = "三天内";
            } else if (taskDeadline.contains("月底")) {
                dl = "两周内";
            } else if (taskDeadline.contains("不着急") || taskDeadline.contains("待定")) {
                dl = "不着急";
            } else {
                dl = "一周内";
            }
        }
        draft.setDeadline(dl);
    }

    private String firstClause(String rawInput) {
        String text = rawInput == null ? "" : rawInput.trim();
        int cut = text.length();
        for (char mark : new char[]{'，', ',', '。', '；', ';'}) {
            int index = text.indexOf(mark);
            if (index > 0 && index < cut) {
                cut = index;
            }
        }
        String clause = text.substring(0, cut).trim();
        return clause.length() > 20 ? clause.substring(0, 20) : clause;
    }

    /** 审核 Agent 语义层：理解变体、上下文与交易意图，返回带证据和置信度的结构化结论 */
    public AiModerationResult moderate(String scene, String text, Map<String, String> context,
                                       List<String> feedbackExamples) {
        if (chatModel == null) {
            return null;
        }
        try {
            StringBuilder prompt = new StringBuilder();
            prompt.append("你是校园二手平台「谦价」的审核 Agent，负责在动作发生前做语义合规裁决。\n");
            prompt.append("场景：").append(sceneLabel(scene)).append("\n");
            prompt.append("待审文本：").append(text == null ? "" : text).append("\n");
            if (context != null && !context.isEmpty()) {
                for (Map.Entry<String, String> entry : context.entrySet()) {
                    if (entry.getValue() != null && !entry.getValue().isBlank()) {
                        prompt.append("上下文 - ").append(entry.getKey()).append("：")
                                .append(entry.getValue()).append("\n");
                    }
                }
            }
            appendFeedbackExamples(prompt, feedbackExamples);
            prompt.append("语义判断任务：\n")
                    .append("1. 识别规避变体的违禁品类（谐音、拆字、拼音缩写、emoji、空格插入），如代考/代写/证件出借/电动车电池/烟酒/处方药；\n")
                    .append("2. 识别站外交易或私下转账引导的变体（如 emoji+微、加我、VX、二维码、先转定金）；\n")
                    .append("3. 识别绝对化用语、与上下文/成色不一致的描述、隐私信息；\n")
                    .append("4. 聊天场景结合前文判断真实交易意图，单句询问不等于违规，不要误杀正常沟通；\n")
                    .append("5. 每条结论必须引用原文中的连续片段作为 evidence，原文没有依据就不要报。\n")
                    .append("请只输出 JSON，不要输出 markdown 代码块，结构：")
                    .append("{\"verdict\":\"block|suggest|pass\",\"summary\":\"一句话概述\",\"findings\":[")
                    .append("{\"verdict\":\"block|suggest\",\"rule\":\"R-401 语义变体\",\"message\":\"判定理由\",")
                    .append("\"fix\":\"可执行的改写建议\",\"evidence\":\"原文连续片段\",\"confidence\":0.85}]}\n")
                    .append("要求：findings 最多 3 条；风险明确才给 block，把握不足给 suggest；")
                    .append("rule 从 R-401 违禁变体 / R-402 站外引流变体 / R-403 交易风险 / R-202 一致性 / ")
                    .append("R-201 绝对化 / R-203 隐私信息 中选择。");
            String answer = chatModel.chat(prompt.toString());
            if (answer == null || answer.isBlank()) {
                return null;
            }
            return objectMapper.readValue(stripFences(answer), AiModerationResult.class);
        } catch (Exception ex) {
            log.warn("LLM 语义审核失败，降级为规则引擎：{}", ex.getMessage());
            return null;
        }
    }

    /** 监控 Agent 的归因层：综合规则信号与行为事实，输出风险标签、证据与建议 */
    public AiRiskAssessment assessRisk(String kind, String title, String content, List<String> signals,
                                       List<String> feedbackExamples) {
        if (chatModel == null) {
            return null;
        }
        try {
            StringBuilder prompt = new StringBuilder();
            prompt.append("你是校园二手平台「谦价」的监控 Agent，只做异步观察与风险归因，不发起对话、不阻断行为。\n");
            prompt.append("观察类型：").append(kindLabel(kind)).append("\n");
            prompt.append("对象：").append(title == null ? "" : title).append("\n");
            prompt.append("事实与内容：").append(content == null ? "" : content).append("\n");
            prompt.append("规则/指标信号：\n");
            if (signals == null || signals.isEmpty()) {
                prompt.append("- 无（未命中固定阈值）\n");
            } else {
                for (String signal : signals) {
                    prompt.append("- ").append(signal).append("\n");
                }
            }
            appendFeedbackExamples(prompt, feedbackExamples);
            prompt.append("请综合判断是否存在需要人工复核的风险，并给出归因。只输出 JSON，不要输出 markdown 代码块，结构：")
                    .append("{\"riskLabel\":\"normal|watch|high\",\"summary\":\"一句话结论\",")
                    .append("\"evidence\":[\"引用给定事实或原文片段\"],\"suggestion\":\"给运营或买家的建议，不超过40字\",")
                    .append("\"confidence\":0.8}\n")
                    .append("要求：没有风险就填 normal，不要为了报而报；证据必须来自给定事实或原文；")
                    .append("只有出现明确异常模式或多项信号叠加时才给 high。");
            String answer = chatModel.chat(prompt.toString());
            if (answer == null || answer.isBlank()) {
                return null;
            }
            return objectMapper.readValue(stripFences(answer), AiRiskAssessment.class);
        } catch (Exception ex) {
            log.warn("LLM 风险归因失败，降级为规则观察：{}", ex.getMessage());
            return null;
        }
    }

    private void appendFeedbackExamples(StringBuilder prompt, List<String> feedbackExamples) {
        if (feedbackExamples == null || feedbackExamples.isEmpty()) {
            return;
        }
        prompt.append("历史人工复核记录（请据此校准，避免重复误报或漏报）：\n");
        for (String example : feedbackExamples) {
            if (example != null && !example.isBlank()) {
                prompt.append("- ").append(example).append("\n");
            }
        }
    }

    private String sceneLabel(String scene) {
        if (scene == null) {
            return "内容发布";
        }
        return switch (scene) {
            case "publish" -> "发布商品";
            case "post" -> "广场帖子";
            case "chat" -> "私聊消息";
            default -> scene;
        };
    }

    private String kindLabel(String kind) {
        if (kind == null) {
            return "内容观察";
        }
        return switch (kind) {
            case "content" -> "广场内容观察";
            case "listing" -> "商品挂售观察";
            case "negotiation" -> "议价过程观察";
            case "dispute" -> "订单与纠纷观察";
            case "chat" -> "私聊风险观察";
            default -> kind;
        };
    }

    public String proposeAgentLine(String taskTitle, String productTitle, int price, int target, int budget) {
        if (chatModel == null) {
            return null;
        }
        try {
            String prompt = "你是校园二手交易平台上的议价助手「小谦」，语气克制、礼貌、简洁，最多45字。\n"
                    + "正在帮同学收购：" + taskTitle + "；候选商品：" + productTitle
                    + "；你的预算：" + budget + " 元；目标价：" + target + " 元。\n"
                    + "请给出下一句议价消息，报价为 " + price + " 元，强调校内面交，不要出现微信/转账等站外交易词。只输出这句话。";
            String answer = chatModel.chat(prompt);
            return sanitizeLine(answer);
        } catch (Exception ex) {
            log.warn("LLM 议价话术生成失败：{}", ex.getMessage());
            return null;
        }
    }

    public String sellerReply(String productTitle, int currentPrice, int target, int round) {
        if (chatModel == null) {
            return null;
        }
        try {
            String prompt = "你在校园二手平台出售「" + productTitle + "」，当前报价 " + currentPrice
                    + " 元，最低可接受 " + target + " 元，这是第 " + round + " 轮沟通。\n"
                    + "请用卖家口吻回复一句不超过35字的话，可以小幅让价但不要低于最低价，不要出现联系方式。只输出这句话。";
            String answer = chatModel.chat(prompt);
            return sanitizeLine(answer);
        } catch (Exception ex) {
            log.warn("LLM 卖家回复生成失败：{}", ex.getMessage());
            return null;
        }
    }

    private AiParsedRequirement parseWithModel(String rawInput, List<Product> catalog) throws Exception {
        StringBuilder catalogText = new StringBuilder();
        int limit = 0;
        for (Product product : catalog) {
            if (limit++ >= 12) {
                break;
            }
            catalogText.append(product.getTitle()).append(" ¥").append(product.getPrice())
                    .append("（").append(product.getCategory()).append("）\n");
        }
        String prompt = "你是校园二手平台的购买需求解析器。请只输出 JSON，不要输出 markdown 代码块。\n"
                + "用户原话：" + rawInput + "\n"
                + "平台在售示例：\n" + catalogText + "\n"
                + "输出结构：{\"budget\":整数,\"category\":\"数码|书籍|生活|运动|乐器|美妆|户外|服饰|其他\","
                + "\"itemName\":\"简短物品名\",\"deadline\":\"时间描述\","
                + "\"needs\":[{\"key\":\"item\",\"label\":\"物品\",\"value\":\"...\",\"source\":\"user|inferred\",\"confidence\":0.9}],"
                + "\"questions\":[{\"id\":\"q-condition\",\"text\":\"成色可以接受到什么程度？\",\"options\":[\"几乎全新\",\"九成新即可\",\"能正常用就行\"]}]}\n"
                + "要求：needs 包含 item/budget/time/place 四项；只有影响议价且原话未提及的字段才生成问题，最多2个；"
                + "question id 只能是 q-condition 或 q-place。";
        String answer = chatModel.chat(prompt);
        if (answer == null || answer.isBlank()) {
            return null;
        }
        String json = stripFences(answer);
        return objectMapper.readValue(json, AiParsedRequirement.class);
    }

    private void normalize(AiParsedRequirement parsed, String rawInput) {
        if (parsed.getBudget() == null || parsed.getBudget() <= 0) {
            parsed.setBudget(extractBudget(rawInput, 500));
        }
        if (parsed.getCategory() == null || parsed.getCategory().isBlank()) {
            parsed.setCategory(ruleParse(rawInput).getCategory());
        }
        if (parsed.getItemName() == null || parsed.getItemName().isBlank()) {
            parsed.setItemName(ruleParse(rawInput).getItemName());
        }
        if (parsed.getDeadline() == null || parsed.getDeadline().isBlank()) {
            parsed.setDeadline(ruleParse(rawInput).getDeadline());
        }
        if (parsed.getNeeds() == null || parsed.getNeeds().isEmpty()) {
            parsed.setNeeds(ruleParse(rawInput).getNeeds());
        }
        if (parsed.getQuestions() == null) {
            parsed.setQuestions(List.of());
        }
        if (parsed.getQuestions().size() > 2) {
            parsed.setQuestions(parsed.getQuestions().subList(0, 2));
        }
        for (Requirement need : parsed.getNeeds()) {
            if (need.getSource() == null) {
                need.setSource("inferred");
            }
            if (need.getConfidence() <= 0) {
                need.setConfidence(0.7);
            }
        }
    }

    public AiParsedRequirement ruleParse(String raw) {
        String text = raw == null ? "" : raw.trim();
        int budget = extractBudget(text, 500);
        String category = "其他";
        for (Map.Entry<String, String> entry : CATEGORY_HINTS.entrySet()) {
            if (text.contains(entry.getKey())) {
                category = entry.getValue();
                break;
            }
        }
        String itemName = "闲置物品";
        for (Map.Entry<String, String> entry : ITEM_NAMES.entrySet()) {
            if (text.contains(entry.getKey())) {
                itemName = entry.getValue();
                break;
            }
        }
        String deadline;
        if (text.contains("今天")) {
            deadline = "今天内";
        } else if (text.contains("明天")) {
            deadline = "明天内";
        } else if (text.contains("月底")) {
            deadline = "月底前";
        } else if (text.contains("本周") || text.contains("这周")) {
            deadline = "本周内";
        } else if (text.contains("周")) {
            deadline = "本周内";
        } else {
            deadline = "时间待定";
        }

        List<ClarifyQuestion> questions = new ArrayList<>();
        if (!Pattern.compile("成色|新|划痕|瑕疵").matcher(text).find()) {
            questions.add(new ClarifyQuestion("q-condition", "成色可以接受到什么程度？",
                    List.of("几乎全新", "九成新即可", "能正常用就行"), null));
        }
        if (!Pattern.compile("校区|面交|自提|送货|地点").matcher(text).find()) {
            questions.add(new ClarifyQuestion("q-place", "希望在哪个校区面交？",
                    List.of("南校区", "北校区", "南苑宿舍", "都可以"), null));
        }

        List<Requirement> needs = List.of(
                new Requirement("item", "物品", itemName, "user", 0.94),
                new Requirement("budget", "预算", "≤ ¥" + budget, "user", 0.98),
                new Requirement("time", "时间", deadline, "user", 0.8),
                new Requirement("place", "交易", "校内面交优先", "inferred", 0.62)
        );

        AiParsedRequirement parsed = new AiParsedRequirement();
        parsed.setBudget(budget);
        parsed.setCategory(category);
        parsed.setItemName(itemName);
        parsed.setDeadline(deadline);
        parsed.setNeeds(new ArrayList<>(needs));
        parsed.setQuestions(questions);
        return parsed;
    }

    private int extractBudget(String raw, int fallback) {
        String text = raw == null ? "" : raw;
        String[] preferred = {
                "预算\\s*(\\d{2,5})",
                "(\\d{2,5})\\s*(?:元|块|以内|左右)"
        };
        for (String regex : preferred) {
            Matcher matcher = Pattern.compile(regex).matcher(text);
            if (matcher.find()) {
                try {
                    return Integer.parseInt(matcher.group(1));
                } catch (NumberFormatException ignored) {
                    return fallback;
                }
            }
        }
        Matcher matcher = Pattern.compile("(\\d{2,5})").matcher(text);
        if (matcher.find()) {
            try {
                return Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private String stripFences(String value) {
        String text = value.trim();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline > 0) {
                text = text.substring(firstNewline + 1);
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

    private String sanitizeLine(String value) {
        if (value == null) {
            return null;
        }
        String line = value.trim().replaceAll("[\"“”]", "");
        if (line.length() > 90) {
            line = line.substring(0, 90);
        }
        return line.isBlank() ? null : line;
    }
}
