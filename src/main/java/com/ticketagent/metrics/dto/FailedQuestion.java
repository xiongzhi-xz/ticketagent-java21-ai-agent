package com.ticketagent.metrics.dto;

import java.math.BigDecimal;

/**
 * 失败问题（低置信度/转人工）Top N 条目。
 */
public record FailedQuestion(
        Long askRecordId,
        String question,
        String category,
        BigDecimal confidenceScore,
        String createdAt
) {}
