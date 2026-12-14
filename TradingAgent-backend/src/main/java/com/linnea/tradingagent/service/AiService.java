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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linnea.tradingagent.config.AppProperties;
import com.linnea.tradingagent.dto.AiParsedRequirement;
import com.linnea.tradingagent.dto.ClarifyQuestion;
import com.linnea.tradingagent.dto.Requirement;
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
    private final ObjectMapper objectMapper = new ObjectMapper();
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
                    List.of("东校区", "西校区", "南苑宿舍", "都可以"), null));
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
