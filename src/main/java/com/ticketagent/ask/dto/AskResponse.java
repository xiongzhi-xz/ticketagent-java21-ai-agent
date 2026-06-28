package com.ticketagent.ask.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 提问记录响应 DTO（非流式，用于历史记录和详情）。
 */
public record AskResponse(
        Long id,
        String question,
        String category,
        String answer,
        String citations,
        BigDecimal confidenceScore,
        String confidenceDetail,
        String status,
        Integer tokenUsed,
        Integer latencyMs,
        LocalDateTime createdAt
) {}
