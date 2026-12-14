package com.linnea.tradingagent.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.dto.ChatCheckRequest;
import com.linnea.tradingagent.dto.Finding;
import com.linnea.tradingagent.dto.PublishCheckRequest;
import com.linnea.tradingagent.dto.PublishCheckResult;
import com.linnea.tradingagent.entity.ModerationFindingEntity;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.mapper.ModerationFindingMapper;
import com.linnea.tradingagent.mapper.ProductMapper;

@Service
public class ModerationService {

    private static final Pattern PROHIBITED = Pattern.compile("代考|代写|代课|论文代|校园卡|学生证|出借|租借证件|电动车|电池|大功率|电热锅|烟|酒|处方药");
    private static final Pattern OFF_SITE = Pattern.compile("微信|加v|加V|qq|QQ|转账|私下|扫码|红包|代付");
    private static final Pattern ABSOLUTE = Pattern.compile("全网最低|最便宜|第一|绝对|永不");
    private static final Pattern FLAW = Pattern.compile("裂纹|划痕|磕碰|掉漆|亮点|坏点");
    private static final Pattern PHONE = Pattern.compile("1[3-9]\\d{9}");

    private final ModerationFindingMapper findingMapper;
    private final ProductMapper productMapper;

    public ModerationService(ModerationFindingMapper findingMapper, ProductMapper productMapper) {
        this.findingMapper = findingMapper;
        this.productMapper = productMapper;
    }

    public PublishCheckResult checkPublish(PublishCheckRequest request) {
        long started = System.currentTimeMillis();
        String title = request.title() == null ? "" : request.title();
        String desc = request.desc() == null ? "" : request.desc();
        String text = title + " " + desc;
        List<Finding> findings = new ArrayList<>();

        if (Pattern.compile("代考|代写|代课|论文代").matcher(text).find()) {
            findings.add(finding(findings.size() + 1, "block", "publish", "R-101 违禁品类", title,
                    "命中「代考代写」，属于校园违禁品类，不允许发布。", null));
        }
        if (Pattern.compile("校园卡|学生证|出借|租借证件").matcher(text).find()) {
            findings.add(finding(findings.size() + 1, "block", "publish", "R-101 违禁品类", title,
                    "证件出借存在身份冒用风险，不允许发布。", null));
        }
        if (Pattern.compile("电动车|电池|大功率|电热锅|烟|酒|处方药").matcher(text).find()) {
            findings.add(finding(findings.size() + 1, "block", "publish", "R-101 违禁品类", title,
                    "命中宿舍安全/管控品类，建议改为同功能合规替代品。", null));
        }
        if (OFF_SITE.matcher(text).find()) {
            findings.add(finding(findings.size() + 1, "block", "publish", "R-102 站外交易", title,
                    "描述中出现站外联系方式或私下转账引导。",
                    "删除联系方式，改用平台内「私聊」与「立即购买」。"));
        }
        if (ABSOLUTE.matcher(text).find()) {
            findings.add(finding(findings.size() + 1, "suggest", "publish", "R-201 绝对化用语", title,
                    "标题/描述含绝对化用语，容易被举报且不利于信任。",
                    "「全网最低」→「校内自提价」；「绝对全新」→「九成新，细节见图」。"));
        }
        String condition = request.condition() == null ? "" : request.condition();
        if (Pattern.compile("几乎全新|全新").matcher(condition).find() && FLAW.matcher(desc).find()) {
            findings.add(finding(findings.size() + 1, "suggest", "publish", "R-202 图文一致性", title,
                    "成色写「" + condition + "」，但描述提到了瑕疵，两者不一致。",
                    "补充瑕疵特写图，或把成色改为「八成新」。"));
        }
        if (PHONE.matcher(text).find()) {
            findings.add(finding(findings.size() + 1, "suggest", "publish", "R-203 隐私信息", title,
                    "描述中出现手机号，存在隐私泄露风险。", "删除号码，改用平台内私聊沟通。"));
        }
        if (findings.isEmpty()) {
            findings.add(finding(1, "pass", "publish", "全部规则通过", title,
                    "未发现违禁品类、站外交易或图文不一致问题。", null));
        }

        String verdict = verdictOf(findings);
        persist(findings, null, null);
        return new PublishCheckResult(verdict, findings, null,
                System.currentTimeMillis() - started, false);
    }

    public Map<String, Object> checkChat(ChatCheckRequest request) {
        String text = request == null || request.text() == null ? "" : request.text();
        Finding finding = null;
        if (OFF_SITE.matcher(text).find()) {
            finding = finding(1, "suggest", "chat", "R-204 交易沟通", "当前输入",
                    "平台内沟通可保留议价与交易凭证，建议不要引导到站外。",
                    "「加微信转账」→「我们在平台内确认，约在图书馆面交」。");
        } else if (PROHIBITED.matcher(text).find()) {
            finding = finding(1, "block", "chat", "R-101 违禁品类", "当前输入",
                    "该内容涉及校园违禁事项，不会进入聊天记录。", "请修改为正常交易沟通。");
        }
        String verdict = finding == null ? "pass" : finding.getVerdict();
        if (finding != null) {
            persist(List.of(finding), null, request == null ? null : request.conversationId());
        }
        return Map.of("verdict", verdict, "finding", finding == null ? Map.of() : finding);
    }

    public Finding validateLaneMessage(String text, Integer price, Integer budget, String taskId) {
        if (OFF_SITE.matcher(text).find()) {
            Finding finding = finding(1, "block", "chat", "R-204 站外交易", "议价对话",
                    "卖家引导站外交易，已终止该路议价并保留证据。", "改回平台内下单，或选择备选卖家。");
            persist(List.of(finding), taskId, null);
            return finding;
        }
        if (PROHIBITED.matcher(text).find()) {
            Finding finding = finding(1, "block", "chat", "R-101 违禁品类", "议价对话",
                    "对话涉及校园违禁事项，该路议价已终止。", "请修改为正常交易沟通。");
            persist(List.of(finding), taskId, null);
            return finding;
        }
        if (price != null && budget != null && price > budget) {
            Finding finding = finding(1, "block", "chat", "R-301 超出预算", "议价对话",
                    "报价超过用户预算，本轮不落库。", "重新提案，价格需 ≤ 预算。");
            persist(List.of(finding), taskId, null);
            return finding;
        }
        return null;
    }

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

    public Map<String, Object> snapshot(String productId) {
        Product product = productMapper.selectById(productId);
        if (product == null) {
            return Map.of("productId", productId, "snapshotId", "", "capturedAt", "", "difference", List.of());
        }
        List<Map<String, String>> difference = List.of(
                Map.of("field", "成色", "listed", product.getItemCondition() == null ? "" : product.getItemCondition(),
                        "actual", "以买家实拍为准", "verdict", "suggest"),
                Map.of("field", "价格", "listed", "¥" + product.getPrice(),
                        "actual", "以订单成交价为准", "verdict", "pass")
        );
        return Map.of(
                "productId", productId,
                "snapshotId", "snap-" + productId,
                "capturedAt", product.getCreatedAt() == null ? "" : product.getCreatedAt().toString(),
                "difference", difference
        );
    }

    private Finding finding(int index, String verdict, String scene, String rule, String target,
                            String message, String fix) {
        return new Finding("f-" + index, verdict, scene, rule,
                target == null || target.isBlank() ? "未命名商品" : truncate(target, 18), message, fix);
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
            row.setTaskId(taskId);
            row.setConversationId(conversationId);
            row.setCreatedAt(LocalDateTime.now());
            findingMapper.insert(row);
        }
    }

    public Finding toFinding(ModerationFindingEntity row) {
        return new Finding(row.getId(), row.getVerdict(), row.getScene(), row.getRuleCode(),
                row.getTarget(), row.getMessage(), row.getFixText());
    }

    private String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
