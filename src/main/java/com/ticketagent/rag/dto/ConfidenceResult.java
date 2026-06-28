package com.ticketagent.rag.dto;

/**
 * 置信度评估结果。
 *
 * @param score     综合置信度分数（0.00 ~ 1.00）
 * @param detail    三票详情 JSON
 * @param isLow     是否低置信度（任一票否决即为 true）
 * @param status    对应的 ask_record 状态：ANSWERED_BY_AI 或 HANDOFF_REQUESTED
 */
public record ConfidenceResult(
        double score,
        ConfidenceDetail detail,
        boolean isLow,
        String status
) {}
