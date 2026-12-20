package com.linnea.tradingagent.dto;

import java.time.LocalDateTime;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class Finding {
    private String id;
    private String verdict;
    private String scene;
    private String rule;
    private String target;
    private String message;
    private String fix;
    /** 命中的原文证据片段（规则命中词或模型引用的原句） */
    private String evidence;
    /** 0~1 置信度；规则硬命中为 1.0 */
    private Double confidence;
    /** 结论来源：rule / llm */
    private String source;
    /** 人工复核结果：confirmed / false_positive */
    private String feedback;
    /** 触发审核的完整原文/上下文快照，供审核员查看详情 */
    private String content;
    /** 关联的议价任务（议价链路拦截时） */
    private String taskId;
    /** 关联的会话（聊天审核时） */
    private String conversationId;
    private LocalDateTime createdAt;

    public Finding(String id, String verdict, String scene, String rule, String target,
                   String message, String fix) {
        this(id, verdict, scene, rule, target, message, fix, null, null, null);
    }

    public Finding(String id, String verdict, String scene, String rule, String target,
                   String message, String fix, String evidence, Double confidence, String source) {
        this.id = id;
        this.verdict = verdict;
        this.scene = scene;
        this.rule = rule;
        this.target = target;
        this.message = message;
        this.fix = fix;
        this.evidence = evidence;
        this.confidence = confidence;
        this.source = source;
    }
}
