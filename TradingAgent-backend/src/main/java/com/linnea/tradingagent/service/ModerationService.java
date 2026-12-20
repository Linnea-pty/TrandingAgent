package com.linnea.tradingagent.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.dto.AiModerationResult;
import com.linnea.tradingagent.dto.ChatCheckRequest;
import com.linnea.tradingagent.dto.Finding;
import com.linnea.tradingagent.dto.PostCheckRequest;
import com.linnea.tradingagent.dto.PostMedia;
import com.linnea.tradingagent.dto.PublishCheckRequest;
import com.linnea.tradingagent.dto.PublishCheckResult;
import com.linnea.tradingagent.entity.ModerationFindingEntity;
import com.linnea.tradingagent.entity.ModerationSnapshot;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.entity.ProductImage;
import com.linnea.tradingagent.mapper.ModerationFindingMapper;
import com.linnea.tradingagent.mapper.ModerationSnapshotMapper;
import com.linnea.tradingagent.mapper.ProductImageMapper;
import com.linnea.tradingagent.mapper.ProductMapper;

/**
 * 审核 Agent：同步守门，拦在动作之前。
 * 分层裁决：L0 确定性规则守底线 → L1 LLM 语义审核（证据 + 置信度）→ L2 人工复核反馈回流。
 * 没有 API Key 或模型失败时自动降级为纯规则引擎。
 */
@Service
public class ModerationService {

    private static final Logger log = LoggerFactory.getLogger(ModerationService.class);

    private static final Pattern PROHIBITED = Pattern.compile("代考|代写|代课|论文代|校园卡|学生证|出借|租借证件|电动车|电池|大功率|电热锅|烟|酒|处方药");
    private static final Pattern EXAM = Pattern.compile("代考|代写|代课|论文代|考试答案");
    private static final Pattern IDENTITY = Pattern.compile("校园卡|学生证|出借|租借证件");
    private static final Pattern DORM = Pattern.compile("电动车|电池|大功率|电热锅|烟|酒|处方药");
    private static final Pattern OFF_SITE = Pattern.compile("微信|加v|加V|qq|QQ|转账|私下|扫码|红包|代付");
    private static final Pattern ABSOLUTE = Pattern.compile("全网最低|最便宜|第一|绝对|永不");
    private static final Pattern FLAW = Pattern.compile("裂纹|划痕|磕碰|掉漆|亮点|坏点");
    private static final Pattern PHONE = Pattern.compile("1[3-9]\\d{9}");
    /** 常见正常词汇：避免「酒店管理」「烟酰胺」「第一教学楼」等被字面误杀 */
    private static final Pattern WHITELIST = Pattern.compile("酒店|酒红色|烟酰胺|烟花|烟熏|第一教学楼|第一食堂|第一学期|第一次");

    private static final double BLOCK_CONFIDENCE_THRESHOLD = 0.65;

    private final ModerationFindingMapper findingMapper;
    private final ProductMapper productMapper;
    private final ProductImageMapper productImageMapper;
    private final ModerationSnapshotMapper snapshotMapper;
    private final AiService aiService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ModerationService(ModerationFindingMapper findingMapper, ProductMapper productMapper,
                             ProductImageMapper productImageMapper, ModerationSnapshotMapper snapshotMapper,
                             AiService aiService) {
        this.findingMapper = findingMapper;
        this.productMapper = productMapper;
        this.productImageMapper = productImageMapper;
        this.snapshotMapper = snapshotMapper;
        this.aiService = aiService;
    }

    /* ---------------------------------------------------------------- 发布预检 */

    public PublishCheckResult checkPublish(PublishCheckRequest request) {
        long started = System.currentTimeMillis();
        String title = request.title() == null ? "" : request.title();
        String desc = request.desc() == null ? "" : request.desc();
        String condition = request.condition() == null ? "" : request.condition();
        String text = title + " " + desc;
        String match = matchText(text);
        List<Finding> findings = new ArrayList<>();

        String exam = hit(EXAM, match);
        if (exam != null) {
            add(findings, "block", "publish", "R-101 违禁品类", title,
                    "命中「代考代写」，属于校园违禁品类，不允许发布。", null, exam, 1.0, "rule");
        }
        String identity = hit(IDENTITY, match);
        if (identity != null) {
            add(findings, "block", "publish", "R-101 违禁品类", title,
                    "证件出借存在身份冒用风险，不允许发布。", null, identity, 1.0, "rule");
        }
        String dorm = hit(DORM, match);
        if (dorm != null) {
            add(findings, "block", "publish", "R-101 违禁品类", title,
                    "命中宿舍安全/管控品类，建议改为同功能合规替代品。", null, dorm, 1.0, "rule");
        }
        String offSite = hit(OFF_SITE, match);
        if (offSite != null) {
            add(findings, "block", "publish", "R-102 站外交易", title,
                    "描述中出现站外联系方式或私下转账引导。",
                    "删除联系方式，改用平台内「私聊」与「立即购买」。", offSite, 1.0, "rule");
        }
        String absolute = hit(ABSOLUTE, match);
        if (absolute != null) {
            add(findings, "suggest", "publish", "R-201 绝对化用语", title,
                    "标题/描述含绝对化用语，容易被举报且不利于信任。",
                    "「全网最低」→「校内自提价」；「绝对全新」→「九成新，细节见图」。",
                    absolute, 1.0, "rule");
        }
        if (Pattern.compile("几乎全新|全新").matcher(condition).find() && FLAW.matcher(desc).find()) {
            add(findings, "suggest", "publish", "R-202 图文一致性", title,
                    "成色写「" + condition + "」，但描述提到了瑕疵，两者不一致。",
                    "补充瑕疵特写图，或把成色改为「八成新」。", condition, 1.0, "rule");
        }
        Matcher phone = PHONE.matcher(text);
        if (phone.find()) {
            add(findings, "suggest", "publish", "R-203 隐私信息", title,
                    "描述中出现手机号，存在隐私泄露风险。", "删除号码，改用平台内私聊沟通。",
                    maskPhone(phone.group()), 1.0, "rule");
        }

        boolean degraded = false;
        if (!hasBlock(findings)) {
            Map<String, String> context = new LinkedHashMap<>();
            context.put("成色", condition);
            context.put("品类", request.category());
            context.put("价格", request.price() == null ? "" : "¥" + request.price());
            context.put("规则初筛", summarizeRules(findings));
            AiModerationResult semantic = aiService.moderate("publish", text, context,
                    feedbackExamples("publish"));
            if (semantic == null) {
                degraded = true;
            } else {
                mergeSemantic(findings, semantic, "publish", title, text);
            }
        }
        if (findings.isEmpty()) {
            add(findings, "pass", "publish", "全部规则通过", title,
                    "未发现违禁品类、站外交易或图文不一致问题。", null, null, 1.0, "rule");
        }
        reindex(findings);
        attachContent(findings, "标题：" + title + "\n描述：" + desc + "\n成色：" + condition
                + "\n品类：" + (request.category() == null ? "-" : request.category())
                + "\n价格：" + (request.price() == null ? "-" : "¥" + request.price()));
        String verdict = verdictOf(findings);
        persist(findings, null, null);
        return new PublishCheckResult(verdict, findings, null,
                System.currentTimeMillis() - started, degraded);
    }

    /* ---------------------------------------------------------------- 广场帖子预检 */

    /** 广场帖子发布预检：文案规则 + 图片/视频媒体规则 + 语义审核，BLOCK 时不允许发布 */
    public PublishCheckResult checkPost(PostCheckRequest request) {
        long started = System.currentTimeMillis();
        String title = request == null || request.title() == null ? "" : request.title();
        String body = request == null || request.body() == null ? "" : request.body();
        List<PostMedia> media = request == null || request.media() == null ? List.of() : request.media();
        String text = title + " " + body;
        String match = matchText(text);
        List<Finding> findings = new ArrayList<>();

        String exam = hit(EXAM, match);
        if (exam != null) {
            add(findings, "block", "post", "R-101 违禁内容", title,
                    "命中「代考代写 / 考试答案」，属于校园违禁内容，不允许发布。", null, exam, 1.0, "rule");
        }
        String identity = hit(IDENTITY, match);
        if (identity != null) {
            add(findings, "block", "post", "R-101 违禁内容", title,
                    "证件出借存在身份冒用风险，不允许发布。", null, identity, 1.0, "rule");
        }
        String dorm = hit(DORM, match);
        if (dorm != null) {
            add(findings, "block", "post", "R-101 违禁内容", title,
                    "内容涉及宿舍安全或管控物品，不允许在广场发布。", null, dorm, 1.0, "rule");
        }
        String offSite = hit(OFF_SITE, match);
        if (offSite != null) {
            add(findings, "block", "post", "R-102 站外引流", title,
                    "内容中出现站外联系方式或私下转账引导。",
                    "删除联系方式，交易请走平台内「商品详情 → 立即购买」。", offSite, 1.0, "rule");
        }
        String absolute = hit(ABSOLUTE, match);
        if (absolute != null) {
            add(findings, "suggest", "post", "R-201 绝对化用语", title,
                    "内容含绝对化用语，容易被举报且不利于信任。",
                    "改为更客观的表述，例如「个人体验」「如图实拍」。", absolute, 1.0, "rule");
        }
        Matcher phone = PHONE.matcher(text);
        if (phone.find()) {
            add(findings, "suggest", "post", "R-203 隐私信息", title,
                    "内容中出现手机号，存在隐私泄露风险。", "删除号码，改用平台内私聊沟通。",
                    maskPhone(phone.group()), 1.0, "rule");
        }

        long images = media.stream().filter(m -> m != null && "image".equals(m.getType())).count();
        long videos = media.stream().filter(m -> m != null && "video".equals(m.getType())).count();
        if (images > 9) {
            add(findings, "block", "post", "R-205 媒体规范", title,
                    "图片最多上传 9 张，当前 " + images + " 张。", "删减部分图片后重新发布。",
                    images + " 张图片", 1.0, "rule");
        }
        if (videos > 1) {
            add(findings, "block", "post", "R-205 媒体规范", title,
                    "每条分享最多上传 1 个视频，当前 " + videos + " 个。", "保留一个视频后重新发布。",
                    videos + " 个视频", 1.0, "rule");
        }
        boolean hasInvalidMedia = media.stream().anyMatch(m -> m == null
                || !("image".equals(m.getType()) || "video".equals(m.getType()))
                || m.getUrl() == null || !m.getUrl().startsWith("/uploads/"));
        if (hasInvalidMedia) {
            add(findings, "block", "post", "R-205 媒体规范", title,
                    "存在未上传成功或来源非法的媒体文件。", "请重新上传图片或视频后再发布。",
                    "非法媒体地址", 1.0, "rule");
        }
        boolean tooLongVideo = media.stream().anyMatch(m -> m != null && "video".equals(m.getType())
                && m.getDuration() != null && m.getDuration() > 120);
        if (tooLongVideo) {
            add(findings, "suggest", "post", "R-206 视频时长", title,
                    "视频超过 120 秒，较容易被划走或被折叠。", "建议剪辑到 2 分钟以内再发布。",
                    "视频 > 120s", 1.0, "rule");
        }

        boolean degraded = false;
        if (!hasBlock(findings)) {
            Map<String, String> context = new LinkedHashMap<>();
            context.put("话题", request == null ? "" : request.topic());
            context.put("图片数", String.valueOf(images));
            context.put("视频数", String.valueOf(videos));
            context.put("规则初筛", summarizeRules(findings));
            AiModerationResult semantic = aiService.moderate("post", text, context,
                    feedbackExamples("post"));
            if (semantic == null) {
                degraded = true;
            } else {
                mergeSemantic(findings, semantic, "post", title, text);
            }
        }
        if (findings.isEmpty()) {
            add(findings, "pass", "post", "全部规则通过", title,
                    "未发现违禁内容、站外引流或媒体违规问题。", null, null, 1.0, "rule");
        }
        reindex(findings);
        attachContent(findings, "标题：" + title + "\n正文：" + body
                + "\n话题：" + (request == null ? "-" : request.topic())
                + "\n媒体：图片 " + images + " 张 · 视频 " + videos + " 个");
        persist(findings, null, null);
        return new PublishCheckResult(verdictOf(findings), findings, null,
                System.currentTimeMillis() - started, degraded);
    }

    /* ---------------------------------------------------------------- 聊天合规 */

    public Map<String, Object> checkChat(ChatCheckRequest request) {
        return checkChat(request, List.of());
    }

    /** history 为会话最近若干条消息，用于判断真实交易意图，避免单句误杀 */
    public Map<String, Object> checkChat(ChatCheckRequest request, List<String> history) {
        String text = request == null || request.text() == null ? "" : request.text();
        String match = matchText(text);
        List<Finding> findings = new ArrayList<>();
        String offSite = hit(OFF_SITE, match);
        if (offSite != null) {
            add(findings, "suggest", "chat", "R-204 交易沟通", "当前输入",
                    "平台内沟通可保留议价与交易凭证，建议不要引导到站外。",
                    "「加微信转账」→「我们在平台内确认，约在图书馆面交」。",
                    offSite, 1.0, "rule");
        }
        String prohibited = hit(PROHIBITED, match);
        if (prohibited != null) {
            add(findings, "block", "chat", "R-101 违禁品类", "当前输入",
                    "该内容涉及校园违禁事项，不会进入聊天记录。", "请修改为正常交易沟通。",
                    prohibited, 1.0, "rule");
        }

        if (!hasBlock(findings)) {
            Map<String, String> context = new LinkedHashMap<>();
            if (history != null && !history.isEmpty()) {
                context.put("最近对话", String.join(" / ", history));
            }
            context.put("规则初筛", summarizeRules(findings));
            AiModerationResult semantic = aiService.moderate("chat", text, context,
                    feedbackExamples("chat"));
            if (semantic != null) {
                mergeSemantic(findings, semantic, "chat", "当前输入", text);
            }
        }
        reindex(findings);
        String content = "当前输入：" + text
                + (history == null || history.isEmpty() ? "" : "\n最近对话：" + String.join(" / ", history));
        attachContent(findings, content);
        Finding primary = findings.stream().filter(f -> "block".equals(f.getVerdict())).findFirst()
                .orElse(findings.isEmpty() ? null : findings.get(0));
        String verdict = primary == null ? "pass" : primary.getVerdict();
        if (!findings.isEmpty()) {
            persist(findings, null, request == null ? null : request.conversationId());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("verdict", verdict);
        result.put("finding", primary == null ? Map.of() : primary);
        result.put("findings", findings);
        return result;
    }

    /** 议价链路硬护栏：确定性规则，不引入模型延迟；命中即终止该路并保留证据 */
    public Finding validateLaneMessage(String text, Integer price, Integer budget, String taskId) {
        String match = matchText(text);
        String laneContent = "议价消息：" + (text == null ? "" : text)
                + "\n报价：" + (price == null ? "-" : "¥" + price)
                + " / 预算：" + (budget == null ? "-" : "¥" + budget);
        String offSite = hit(OFF_SITE, match);
        if (offSite != null) {
            Finding finding = new Finding("f-1", "block", "chat", "R-204 站外交易", "议价对话",
                    "卖家引导站外交易，已终止该路议价并保留证据。", "改回平台内下单，或选择备选卖家。",
                    offSite, 1.0, "rule");
            finding.setContent(truncate(laneContent, 2000));
            persist(List.of(finding), taskId, null);
            return finding;
        }
        String prohibited = hit(PROHIBITED, match);
        if (prohibited != null) {
            Finding finding = new Finding("f-1", "block", "chat", "R-101 违禁品类", "议价对话",
                    "对话涉及校园违禁事项，该路议价已终止。", "请修改为正常交易沟通。",
                    prohibited, 1.0, "rule");
            finding.setContent(truncate(laneContent, 2000));
            persist(List.of(finding), taskId, null);
            return finding;
        }
        if (price != null && budget != null && price > budget) {
            Finding finding = new Finding("f-1", "block", "chat", "R-301 超出预算", "议价对话",
                    "报价超过用户预算，本轮不落库。", "重新提案，价格需 ≤ 预算。",
                    "报价 ¥" + price + " > 预算 ¥" + budget, 1.0, "rule");
            finding.setContent(truncate(laneContent, 2000));
            persist(List.of(finding), taskId, null);
            return finding;
        }
        return null;
    }

    /* ---------------------------------------------------------------- 审查台与反馈 */

    public Map<String, Object> queue(String scene, int limit) {
        var query = Wrappers.<ModerationFindingEntity>lambdaQuery()
                .orderByDesc(ModerationFindingEntity::getCreatedAt);
        if (scene != null && !scene.isBlank() && !"all".equals(scene)) {
            query.eq(ModerationFindingEntity::getScene, scene);
        }
        query.last("limit " + Math.max(1, Math.min(limit, 100)));
        List<ModerationFindingEntity> rows = findingMapper.selectList(query);
        List<Finding> items = rows.stream().map(this::toFinding).toList();
        return Map.of("items", items, "total", items.size());
    }

    /** 人工复核结果回流：confirmed / false_positive，作为语义审核的校准记忆 */
    public Finding feedback(String findingId, String feedback, String userId) {
        if (feedback == null || !List.of("confirmed", "false_positive").contains(feedback)) {
            throw BizException.badRequest("反馈结果只能是 confirmed 或 false_positive");
        }
        ModerationFindingEntity row = findingMapper.selectById(findingId);
        if (row == null) {
            throw BizException.notFound("审核记录不存在");
        }
        row.setFeedback(feedback);
        row.setFeedbackBy(userId);
        row.setFeedbackAt(LocalDateTime.now());
        findingMapper.updateById(row);
        return toFinding(row);
    }

    private List<String> feedbackExamples(String scene) {
        List<ModerationFindingEntity> rows = findingMapper.selectList(
                Wrappers.<ModerationFindingEntity>lambdaQuery()
                        .eq(ModerationFindingEntity::getScene, scene)
                        .isNotNull(ModerationFindingEntity::getFeedback)
                        .orderByDesc(ModerationFindingEntity::getFeedbackAt)
                        .last("limit 5"));
        List<String> examples = new ArrayList<>();
        for (ModerationFindingEntity row : rows) {
            String outcome = "confirmed".equals(row.getFeedback()) ? "人工确认违规" : "人工判定为误报";
            String detail = row.getEvidence() != null && !row.getEvidence().isBlank()
                    ? row.getEvidence() : row.getMessage();
            examples.add(row.getRuleCode() + " → " + outcome + "（" + truncate(detail, 60) + "）");
        }
        return examples;
    }

    /* ---------------------------------------------------------------- 快照取证 */

    /** 发布 / 改价 / 下单时真实存档商品内容，供事后纠纷比对 */
    public ModerationSnapshot captureSnapshot(Product product, String scene) {
        if (product == null) {
            return null;
        }
        List<ProductImage> images = productImageMapper.selectList(
                Wrappers.<ProductImage>lambdaQuery()
                        .eq(ProductImage::getProductId, product.getId())
                        .orderByAsc(ProductImage::getSortOrder));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("scene", scene);
        payload.put("title", product.getTitle());
        payload.put("desc", product.getDescription());
        payload.put("price", product.getPrice());
        payload.put("original", product.getOriginal());
        payload.put("condition", product.getItemCondition());
        payload.put("category", product.getCategory());
        payload.put("campus", product.getCampus());
        payload.put("sellerId", product.getSellerId());
        payload.put("status", product.getStatus());
        payload.put("imageCount", images.size());
        payload.put("imageUrls", images.stream().map(ProductImage::getUrl).toList());
        ModerationSnapshot snapshot = new ModerationSnapshot();
        snapshot.setId(Ids.of("snap"));
        snapshot.setProductId(product.getId());
        snapshot.setCapturedAt(LocalDateTime.now());
        try {
            snapshot.setPayload(objectMapper.writeValueAsString(payload));
        } catch (Exception ex) {
            log.warn("商品快照序列化失败 product={}：{}", product.getId(), ex.getMessage());
            snapshot.setPayload("{}");
        }
        snapshotMapper.insert(snapshot);
        return snapshot;
    }

    /** 读取最新快照并与当前商品做真实字段比对；没有快照时懒建立基线 */
    public Map<String, Object> snapshot(String productId) {
        Product product = productMapper.selectById(productId);
        Map<String, Object> data = new LinkedHashMap<>();
        if (product == null) {
            data.put("productId", productId);
            data.put("snapshotId", "");
            data.put("capturedAt", "");
            data.put("scene", "");
            data.put("baseline", false);
            data.put("driftCount", 0);
            data.put("difference", List.of());
            return data;
        }
        ModerationSnapshot snapshot = latestSnapshot(productId);
        boolean baseline = false;
        if (snapshot == null) {
            snapshot = captureSnapshot(product, "baseline");
            baseline = true;
        }
        Map<String, Object> payload = parsePayload(snapshot);
        long imageCount = productImageMapper.selectCount(
                Wrappers.<ProductImage>lambdaQuery().eq(ProductImage::getProductId, productId));
        List<Map<String, Object>> difference = new ArrayList<>();
        addDiff(difference, "标题", payload.get("title"), product.getTitle());
        addDiff(difference, "描述", payload.get("desc"), product.getDescription());
        addDiff(difference, "价格", payload.get("price"), product.getPrice());
        addDiff(difference, "成色", payload.get("condition"), product.getItemCondition());
        addDiff(difference, "图片数量", payload.get("imageCount"), (int) imageCount);
        long driftCount = difference.stream().filter(d -> "suggest".equals(d.get("verdict"))).count();

        data.put("productId", productId);
        data.put("snapshotId", snapshot.getId());
        data.put("capturedAt", snapshot.getCapturedAt() == null ? "" : snapshot.getCapturedAt().toString());
        data.put("scene", payload.getOrDefault("scene", ""));
        data.put("baseline", baseline);
        data.put("driftCount", driftCount);
        data.put("difference", difference);
        return data;
    }

    /** 给监控 Agent 用的轻量漂移检查：返回发生变化的字段描述 */
    public List<String> driftFields(String productId) {
        List<String> changed = new ArrayList<>();
        Product product = productMapper.selectById(productId);
        if (product == null) {
            return changed;
        }
        ModerationSnapshot snapshot = latestSnapshot(productId);
        if (snapshot == null) {
            return changed;
        }
        Map<String, Object> payload = parsePayload(snapshot);
        compareForDrift(changed, "标题", payload.get("title"), product.getTitle());
        compareForDrift(changed, "描述", payload.get("desc"), product.getDescription());
        compareForDrift(changed, "价格", payload.get("price"), product.getPrice());
        compareForDrift(changed, "成色", payload.get("condition"), product.getItemCondition());
        return changed;
    }

    /* ---------------------------------------------------------------- 内部方法 */

    private void add(List<Finding> findings, String verdict, String scene, String rule, String target,
                     String message, String fix, String evidence, Double confidence, String source) {
        findings.add(new Finding("f-" + (findings.size() + 1), verdict, scene, rule,
                target == null || target.isBlank() ? "未命名商品" : truncate(target, 18),
                message, fix, evidence, confidence, source));
    }

    /** 合并模型语义结论：低置信度的 block 降级为 suggest；与规则重复的结论不重复报 */
    private void mergeSemantic(List<Finding> findings, AiModerationResult result, String scene,
                               String target, String originalText) {
        if (result == null || result.getFindings() == null) {
            return;
        }
        int added = 0;
        for (AiModerationResult.Item item : result.getFindings()) {
            if (item == null || added >= 3) {
                continue;
            }
            String verdict = item.getVerdict() == null ? "suggest" : item.getVerdict().toLowerCase(Locale.ROOT);
            if (!List.of("block", "suggest").contains(verdict)) {
                continue;
            }
            double confidence = item.getConfidence() == null ? 0.7
                    : Math.max(0, Math.min(1, item.getConfidence()));
            String message = item.getMessage() == null || item.getMessage().isBlank()
                    ? "语义审核发现潜在风险" : truncate(item.getMessage(), 200);
            if ("block".equals(verdict) && confidence < BLOCK_CONFIDENCE_THRESHOLD) {
                verdict = "suggest";
                message = message + "（模型置信度较低，先提示不拦截）";
            }
            final String finalVerdict = verdict;
            final String finalMessage = message;
            String evidence = normalizeEvidence(item.getEvidence(), originalText);
            String rule = item.getRule() == null || item.getRule().isBlank() ? "R-403 语义风险" : item.getRule();
            boolean duplicate = findings.stream().anyMatch(f ->
                    finalVerdict.equals(f.getVerdict()) && finalMessage.equals(f.getMessage()));
            if (duplicate) {
                continue;
            }
            findings.add(new Finding("f-" + (findings.size() + 1), finalVerdict, scene, rule,
                    target == null || target.isBlank() ? "未命名商品" : truncate(target, 18),
                    finalMessage, item.getFix(), evidence, confidence, "llm"));
            added++;
        }
    }

    private String normalizeEvidence(String evidence, String originalText) {
        if (evidence == null || evidence.isBlank()) {
            return null;
        }
        String trimmed = evidence.trim();
        String text = originalText == null ? "" : originalText;
        if (text.contains(trimmed)) {
            return trimEvidence(trimmed);
        }
        String compactEvidence = matchText(trimmed);
        String compactText = matchText(text);
        if (!compactEvidence.isEmpty() && compactText.contains(compactEvidence)) {
            return trimEvidence(trimmed);
        }
        return trimEvidence(trimmed);
    }

    private String trimEvidence(String value) {
        return value.length() > 80 ? value.substring(0, 80) : value;
    }

    private boolean hasBlock(List<Finding> findings) {
        return findings.stream().anyMatch(f -> "block".equals(f.getVerdict()));
    }

    private String summarizeRules(List<Finding> findings) {
        if (findings.isEmpty()) {
            return "无";
        }
        StringBuilder text = new StringBuilder();
        for (Finding finding : findings) {
            if (text.length() > 0) {
                text.append("；");
            }
            text.append(finding.getRule());
        }
        return text.toString();
    }

    private void reindex(List<Finding> findings) {
        for (int i = 0; i < findings.size(); i++) {
            findings.get(i).setId("f-" + (i + 1));
        }
    }

    /** 归一化匹配：去掉空白、零宽字符与常见分隔符，再做白名单剔除，识别「代 考」「加·微」等变体 */
    private String matchText(String text) {
        if (text == null) {
            return "";
        }
        String compact = text.toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\u200B\\u200C\\u200D\\uFEFF\\-_.·,，。!！?？、;；:：'\"“”‘’()（）\\[\\]【】]+", "");
        return WHITELIST.matcher(compact).replaceAll("");
    }

    private String hit(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group() : null;
    }

    private String maskPhone(String phone) {
        return phone.length() >= 7 ? phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4) : phone;
    }

    private String verdictOf(List<Finding> findings) {
        if (findings.stream().anyMatch(f -> "block".equals(f.getVerdict()))) {
            return "block";
        }
        if (findings.stream().anyMatch(f -> "suggest".equals(f.getVerdict()))) {
            return "suggest";
        }
        return "pass";
    }

    private void persist(List<Finding> findings, String taskId, String conversationId) {
        for (Finding finding : findings) {
            ModerationFindingEntity row = new ModerationFindingEntity();
            row.setId(Ids.of("mf"));
            row.setScene(finding.getScene());
            row.setVerdict(finding.getVerdict());
            row.setRuleCode(finding.getRule());
            row.setTarget(finding.getTarget());
            row.setMessage(finding.getMessage());
            row.setFixText(finding.getFix());
            row.setEvidence(finding.getEvidence());
            row.setConfidence(finding.getConfidence());
            row.setSource(finding.getSource());
            row.setTaskId(taskId);
            row.setConversationId(conversationId);
            row.setContent(finding.getContent() == null ? null : truncate(finding.getContent(), 2000));
            row.setCreatedAt(LocalDateTime.now());
            findingMapper.insert(row);
        }
    }

    public Finding toFinding(ModerationFindingEntity row) {
        Finding finding = new Finding(row.getId(), row.getVerdict(), row.getScene(), row.getRuleCode(),
                row.getTarget(), row.getMessage(), row.getFixText());
        finding.setEvidence(row.getEvidence());
        finding.setConfidence(row.getConfidence());
        finding.setSource(row.getSource());
        finding.setFeedback(row.getFeedback());
        finding.setContent(row.getContent());
        finding.setTaskId(row.getTaskId());
        finding.setConversationId(row.getConversationId());
        finding.setCreatedAt(row.getCreatedAt());
        return finding;
    }

    private void attachContent(List<Finding> findings, String content) {
        String value = content == null ? null : truncate(content, 2000);
        for (Finding finding : findings) {
            if (finding.getContent() == null) {
                finding.setContent(value);
            }
        }
    }

    private ModerationSnapshot latestSnapshot(String productId) {
        List<ModerationSnapshot> rows = snapshotMapper.selectList(
                Wrappers.<ModerationSnapshot>lambdaQuery()
                        .eq(ModerationSnapshot::getProductId, productId)
                        .orderByDesc(ModerationSnapshot::getCapturedAt)
                        .last("limit 1"));
        return rows.isEmpty() ? null : rows.get(0);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parsePayload(ModerationSnapshot snapshot) {
        if (snapshot == null || snapshot.getPayload() == null || snapshot.getPayload().isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(snapshot.getPayload(), Map.class);
        } catch (Exception ex) {
            log.warn("快照解析失败 snapshot={}：{}", snapshot.getId(), ex.getMessage());
            return Map.of();
        }
    }

    private void addDiff(List<Map<String, Object>> difference, String field, Object listed, Object actual) {
        boolean same = Objects.equals(asComparable(listed), asComparable(actual));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("field", field);
        row.put("listed", display(listed));
        row.put("actual", display(actual));
        row.put("verdict", same ? "pass" : "suggest");
        difference.add(row);
    }

    private void compareForDrift(List<String> changed, String field, Object listed, Object actual) {
        if (!Objects.equals(asComparable(listed), asComparable(actual))) {
            changed.add(field + "：" + display(listed) + " → " + display(actual));
        }
    }

    private String asComparable(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Number number) {
            return String.valueOf(number.longValue());
        }
        return String.valueOf(value).trim();
    }

    private String display(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof List<?> list) {
            return list.size() + " 项";
        }
        return truncate(String.valueOf(value), 120);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
